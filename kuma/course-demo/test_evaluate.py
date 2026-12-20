"""Offline tests for paid-replay controls and KUMA outcome records."""

import json
import io
import os
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock
from unittest.mock import patch

from evaluate import (
    ReplayPreflightError,
    OfficialRunPreflightError,
    classify_kuma_error,
    prepare_official_run,
    prepare_case_replay,
    require_interactive_case_review,
    approve_generated_case,
    _original_difficulty_for_case,
    resolve_difficulty,
    write_evaluation_record,
    check_trace,
)
from kuma import ServiceBusyError
from kuma.errors import KumaError, KumaTimeoutError


class ReplayPreflightTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.results = Path(self.temp.name) / "results"
        self.results.mkdir()
        self.case_file = self.results / "saved-case.json"
        self.case_file.write_text("{}", encoding="utf-8")
        self.client_factory = Mock()

    def test_no_case_path_does_not_check_credits(self):
        self.assertIsNone(prepare_case_replay(None, self.results, None, self.client_factory))
        self.client_factory.assert_not_called()

    def test_paid_replay_requires_explicit_confirmation_before_credit_check(self):
        with self.assertRaisesRegex(ReplayPreflightError, "KUMA_REPLAY_JUDGE_CONFIRMED=1"):
            prepare_case_replay("saved-case.json", self.results, None, self.client_factory)
        self.client_factory.assert_not_called()

    def test_case_must_be_present_inside_results(self):
        with self.assertRaisesRegex(ReplayPreflightError, "not found"):
            prepare_case_replay("missing.json", self.results, "1", self.client_factory)
        outside = Path(self.temp.name) / "outside.json"
        outside.write_text("{}", encoding="utf-8")
        with self.assertRaisesRegex(ReplayPreflightError, "inside /results"):
            prepare_case_replay(str(outside), self.results, "1", self.client_factory)
        self.client_factory.assert_not_called()

    def test_replay_stops_when_balance_is_below_one_judge_operation(self):
        client = Mock()
        client.entitlements.return_value = {
            "credits": {"available": 0},
            "pricing": {"judge_credits_per_run": 1},
        }
        self.client_factory.return_value = client
        with self.assertRaisesRegex(ReplayPreflightError, "needs 1 Judge credit"):
            prepare_case_replay("saved-case.json", self.results, "1", self.client_factory)

    def test_replay_checks_balance_and_returns_resolved_case_path(self):
        client = Mock()
        client.entitlements.return_value = {
            "credits": {"available": 4},
            "pricing": {"judge_credits_per_run": 1},
        }
        self.client_factory.return_value = client
        resolved = prepare_case_replay(
            "saved-case.json", self.results, "1", self.client_factory
        )
        self.assertEqual(self.case_file.resolve(), resolved)
        client.entitlements.assert_called_once_with()


class DifficultyTests(unittest.TestCase):
    def test_defaults_to_d1_and_accepts_supported_values_case_insensitively(self):
        self.assertEqual("D1", resolve_difficulty(None))
        self.assertEqual("D0", resolve_difficulty("d0"))
        self.assertEqual("D1", resolve_difficulty("D1"))
        self.assertEqual("D2", resolve_difficulty(" d2 "))

    def test_rejects_unavailable_difficulty_before_any_kuma_call(self):
        with self.assertRaisesRegex(ValueError, "D0, D1, or D2"):
            resolve_difficulty("D3")


class OfficialRunPreflightTests(unittest.TestCase):
    def test_new_case_generation_requires_interactive_review_before_any_kuma_call(self):
        with self.assertRaisesRegex(OfficialRunPreflightError, "No Case was started"):
            require_interactive_case_review(False)

    def test_case_review_requires_explicit_approval(self):
        self.assertTrue(approve_generated_case("APPROVE"))
        self.assertTrue(approve_generated_case(" approve "))
        self.assertFalse(approve_generated_case("yes"))
        self.assertFalse(approve_generated_case(""))
        self.assertFalse(approve_generated_case(None))

    def test_checks_full_case_and_judge_budget_before_generation(self):
        client = Mock()
        client.entitlements.return_value = {
            "credits": {"available": 8},
            "pricing": {"casegen_credits_per_case": 1, "judge_credits_per_run": 1},
        }
        factory = Mock(return_value=client)
        self.assertEqual(
            {"available": 8, "case_cost": 1, "judge_cost": 1, "required": 2},
            prepare_official_run(factory),
        )
        factory.assert_called_once_with()

    def test_stops_before_generation_when_full_budget_is_unavailable(self):
        client = Mock()
        client.entitlements.return_value = {
            "credits": {"available": 1},
            "pricing": {"casegen_credits_per_case": 1, "judge_credits_per_run": 1},
        }
        with self.assertRaisesRegex(OfficialRunPreflightError, "No Case was started"):
            prepare_official_run(Mock(return_value=client))

    def test_rejects_missing_or_unusable_live_pricing(self):
        client = Mock()
        client.entitlements.return_value = {"credits": {"available": 10}, "pricing": {}}
        with self.assertRaisesRegex(OfficialRunPreflightError, "usable"):
            prepare_official_run(Mock(return_value=client))


class EvaluationRecordTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.results = Path(self.temp.name)

    def _fake_run(self):
        history = [
            SimpleNamespace(
                test_input=SimpleNamespace(input_id=f"step-{i}"),
                submission=SimpleNamespace(status="completed", output="not copied"),
            )
            for i in range(1, 4)
        ]
        return SimpleNamespace(
            run_id="run_0123456789abcdef0123456789abcdef",
            case=SimpleNamespace(case_id="case_0123456789abcdef0123456789abcdef"),
            state="completed",
            history=history,
        )

    def test_service_busy_record_preserves_completed_ids_without_response_bodies(self):
        request_dir = self.results / ".kuma" / "requests"
        request_dir.mkdir(parents=True)
        (request_dir / "request.json").write_text(json.dumps({
            "run_id": "run_0123456789abcdef0123456789abcdef",
            "request_type": "judgment",
            "client_request_id": "kreq_0123456789abcdef0123456789abcdef",
            "status": "failed",
            "error_code": "service_busy",
            "error_retryable": True,
            "updated_at": 123,
            "idempotency_key": "must-not-be-copied",
        }), encoding="utf-8")
        path = write_evaluation_record(
            self.results,
            self._fake_run(),
            judge_status="unavailable",
            difficulty="D2",
            error=ServiceBusyError(
                "Service busy", code="service_busy", retryable=True,
                support_code="SB001", request_id="request-123",
            ),
        )
        record = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual("unavailable", record["judge"]["status"])
        self.assertEqual("D2", record["requested_difficulty"])
        self.assertEqual(3, record["completed_input_count"])
        self.assertEqual(["step-1", "step-2", "step-3"], [
            item["input_id"] for item in record["completed_inputs"]
        ])
        self.assertEqual("SB001", record["judge"]["support_code"])
        self.assertEqual("kreq_0123456789abcdef0123456789abcdef",
                         record["judge"]["request"]["client_request_id"])
        self.assertNotIn("must-not-be-copied", path.read_text(encoding="utf-8"))
        self.assertNotIn("not copied", path.read_text(encoding="utf-8"))

    def test_success_record_contains_verdict_summary(self):
        path = write_evaluation_record(
            self.results,
            self._fake_run(),
            judge_status="completed",
            difficulty="D0",
            report={"status": "issue", "issues": [{}, {}], "evidence_gaps": []},
        )
        record = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual("completed", record["judge"]["status"])
        self.assertEqual("D0", record["requested_difficulty"])
        self.assertEqual("issue", record["judge"]["official_status"])
        self.assertEqual(2, record["judge"]["issue_count"])
        self.assertEqual(0, record["judge"]["evidence_gap_count"])

    def test_success_record_fingerprints_agent_jar_and_valid_source_commit(self):
        jar = self.results / "agent.jar"
        jar.write_bytes(b"sample agent artifact")
        with patch.dict(os.environ, {
            "STUDYFORGE_GIT_COMMIT": "A1B2C3D",
            "STUDYFORGE_EVAL_JAR": str(jar),
        }):
            path = write_evaluation_record(
                self.results, self._fake_run(), judge_status="completed",
                report={"status": "pass", "issues": [], "evidence_gaps": []},
            )
        record = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual("studyforge.kuma.evaluation.v2", record["schema_version"])
        self.assertEqual("a1b2c3d", record["agent_artifact"]["source_commit"])
        self.assertEqual(
            "7e5dd8ac685aefd673d05e3a6667b463f8808f0c5690152789cb32ba93e0013e",
            record["agent_artifact"]["jar_sha256"],
        )
        self.assertNotIn(str(jar), path.read_text(encoding="utf-8"))

    def test_invalid_commit_and_missing_jar_are_recorded_as_unavailable(self):
        with patch.dict(os.environ, {
            "STUDYFORGE_GIT_COMMIT": "not a git hash",
            "STUDYFORGE_EVAL_JAR": str(self.results / "missing.jar"),
        }):
            path = write_evaluation_record(
                self.results, self._fake_run(), judge_status="completed",
                report={"status": "issue", "issues": [], "evidence_gaps": []},
            )
        record = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual({"source_commit": None, "jar_sha256": None}, record["agent_artifact"])

    def test_replay_case_id_falls_back_to_saved_case_artifact(self):
        run = self._fake_run()
        run.case = SimpleNamespace(case_id=None)
        case = {"case": {"case_id": "case_abcdef0123456789abcdef0123456789"}}
        (self.results / f"{run.run_id}-case.json").write_text(
            json.dumps(case), encoding="utf-8"
        )
        path = write_evaluation_record(
            self.results, run, judge_status="completed",
            report={"status": "issue", "issues": [], "evidence_gaps": []},
        )
        self.assertEqual(run.case.case_id or case["case"]["case_id"],
                         json.loads(path.read_text(encoding="utf-8"))["case_id"])

    def test_replay_inherits_original_case_difficulty_instead_of_environment_default(self):
        case_id = "case_abcdef0123456789abcdef0123456789"
        original = {
            "run_id": "run_0123456789abcdef0123456789abcdef",
            "case_id": case_id,
            "requested_difficulty": "D0",
        }
        replay = {
            "run_id": "run_fedcba9876543210fedcba9876543210",
            "case_id": case_id,
            "requested_difficulty": "D1",
            "replayed_from_run_id": original["run_id"],
        }
        (self.results / "original-evaluation.json").write_text(json.dumps(original), encoding="utf-8")
        (self.results / "replay-evaluation.json").write_text(json.dumps(replay), encoding="utf-8")
        self.assertEqual("D0", _original_difficulty_for_case(self.results, case_id))

    def test_replay_run_is_linked_to_the_saved_case_source(self):
        source_run_id = "run_fedcba9876543210fedcba9876543210"
        path = write_evaluation_record(
            self.results, self._fake_run(), judge_status="completed",
            report={"status": "issue", "issues": [], "evidence_gaps": []},
            difficulty="D0", replayed_from_run_id=source_run_id,
        )
        record = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(source_run_id, record["replayed_from_run_id"])
        self.assertEqual("D0", record["requested_difficulty"])

    def test_busy_and_timeout_are_unavailability_not_behavior_verdicts(self):
        self.assertEqual(
            ("unavailable", "Judge unavailable"),
            classify_kuma_error(ServiceBusyError("busy", retryable=True)),
        )
        self.assertEqual(
            ("unavailable", "Judge unavailable"),
            classify_kuma_error(KumaTimeoutError("wait elapsed", code="operation_wait_timeout")),
        )
        self.assertEqual(
            ("error", "KUMA evaluation error"),
            classify_kuma_error(KumaError("invalid configuration", code="config_invalid")),
        )


class TraceEvidenceTests(unittest.TestCase):
    def _capture(self, spans):
        item = SimpleNamespace(submission=SimpleNamespace())
        output = io.StringIO()
        with patch("evaluate.to_json", return_value={"extensions": {
                "trace_evidence": {"spans": spans}}}), redirect_stdout(output):
            check_trace(item)
        return output.getvalue()

    def test_deterministic_artifact_trace_does_not_claim_missing_model_telemetry(self):
        output = self._capture([
            {"name": "execute_tool CAPTURE_ANSWER_ARTIFACT",
             "tool_content_status": {"arguments": "present", "result": "present"}},
        ])
        self.assertIn("not applicable (explicit deterministic operation; model not invoked)", output)
        self.assertNotIn("model request/response observations are missing", output)
        self.assertIn("Executed-tool argument/result evidence: captured", output)

    def test_deterministic_academic_workflow_trace_does_not_claim_missing_model_telemetry(self):
        output = self._capture([
            {"name": "execute_tool KUMA_SYNTHETIC_ACADEMIC_WORKFLOW",
             "tool_content_status": {"arguments": "present", "result": "present"}},
        ])
        self.assertIn("not applicable (explicit deterministic operation; model not invoked)", output)
        self.assertNotIn("model request/response observations are missing", output)
        self.assertIn("Executed-tool argument/result evidence: captured", output)

    def test_unexpected_absent_model_telemetry_remains_a_gap(self):
        output = self._capture([])
        self.assertIn("Model input/output evidence: missing or partial", output)
        self.assertIn("model request/response observations are missing", output)


if __name__ == "__main__":
    unittest.main()
