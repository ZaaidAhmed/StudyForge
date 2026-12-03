"""Evaluate one Kuma Case using one persistent Java Agent session."""

import json
import hashlib
import os
import re
import sys
from collections.abc import Mapping
from pathlib import Path

from kuma import KumaClient, KumaError, create_run, to_json
from kuma.otlp import OtlpTraceReceiver

from java_session import JavaSession

_PUBLIC_ID = re.compile(r"^[A-Za-z0-9_-]{1,128}$")
_CLIENT_REQUEST_ID = re.compile(r"^kreq_[a-f0-9]{32}$")
_DIFFICULTIES = {"D0", "D1", "D2"}
_SOURCE_COMMIT = re.compile(r"^[0-9a-f]{7,40}$")


class ReplayPreflightError(ValueError):
    """Reject an unsafe or unconfirmed paid replay before agent execution."""


class OfficialRunPreflightError(ValueError):
    """Reject a new official Case run when its full credit budget is unavailable."""


def resolve_difficulty(value):
    """Validate the requested KUMA Case-generation difficulty before any API call."""
    difficulty = (value or "D1").strip().upper()
    if difficulty not in _DIFFICULTIES:
        raise ValueError("KUMA_DIFFICULTY must be one of D0, D1, or D2.")
    return difficulty


def prepare_official_run(client_factory=KumaClient):
    """Check available Case-generation and Judge credits before starting a paid run."""
    try:
        entitlements = client_factory().entitlements()
    except KumaError as exc:
        raise OfficialRunPreflightError(
            f"KUMA credit check failed ({exc.code}); no Case was started."
        ) from None
    credits = entitlements.get("credits", {})
    pricing = entitlements.get("pricing", {})
    available = credits.get("available") if isinstance(credits, Mapping) else None
    case_cost = pricing.get("casegen_credits_per_case") if isinstance(pricing, Mapping) else None
    judge_cost = pricing.get("judge_credits_per_run") if isinstance(pricing, Mapping) else None
    values = (available, case_cost, judge_cost)
    if any(isinstance(value, bool) or not isinstance(value, int) or value < 0 for value in values):
        raise OfficialRunPreflightError("KUMA did not return a usable Case and Judge credit balance.")
    required = case_cost + judge_cost
    if required < 1:
        raise OfficialRunPreflightError("KUMA returned an invalid price for an official run.")
    if available < required:
        raise OfficialRunPreflightError(
            f"An official run needs {required} credits ({case_cost} Case + {judge_cost} Judge); "
            f"only {available} are available. No Case was started."
        )
    return {"available": available, "case_cost": case_cost,
            "judge_cost": judge_cost, "required": required}


def classify_kuma_error(error):
    """Separate an unavailable KUMA Judge from an agent behavior verdict."""
    if error.code in {"service_busy", "operation_wait_timeout", "timeout"}:
        return "unavailable", "Judge unavailable"
    return "error", "KUMA evaluation error"


def prepare_case_replay(case_path, results_dir, confirmation, client_factory=KumaClient):
    """Validate an explicit saved-Case replay and its one-Judge credit budget."""
    if not case_path:
        return None
    if confirmation != "1":
        raise ReplayPreflightError(
            "Saved-Case replay requires KUMA_REPLAY_JUDGE_CONFIRMED=1; "
            "it starts one Judge operation and may use one Judge credit."
        )

    results_root = Path(results_dir).resolve()
    requested = Path(case_path)
    resolved = requested.resolve() if requested.is_absolute() else (results_root / requested).resolve()
    try:
        resolved.relative_to(results_root)
    except ValueError:
        raise ReplayPreflightError("KUMA_CASE_PATH must point inside /results.") from None
    if not resolved.is_file():
        raise ReplayPreflightError("The saved KUMA Case file was not found in /results.")

    try:
        entitlements = client_factory().entitlements()
    except KumaError as exc:
        raise ReplayPreflightError(
            f"KUMA credit check failed ({exc.code}); replay was not started."
        ) from None
    credits = entitlements.get("credits", {})
    pricing = entitlements.get("pricing", {})
    available = credits.get("available") if isinstance(credits, Mapping) else None
    judge_cost = pricing.get("judge_credits_per_run") if isinstance(pricing, Mapping) else None
    if (isinstance(available, bool) or not isinstance(available, int)
            or isinstance(judge_cost, bool) or not isinstance(judge_cost, int)
            or judge_cost < 1):
        raise ReplayPreflightError("KUMA did not return a usable Judge-credit balance.")
    if available < judge_cost:
        raise ReplayPreflightError(
            f"Replay needs {judge_cost} Judge credit(s); {available} are available."
        )
    print(
        f"Replay preflight passed: one Judge operation costs {judge_cost} credit(s); "
        f"{available} currently available."
    )
    return resolved


def _safe_request_metadata(results_dir, run_id):
    """Read only public identifiers and status from this Run's local request record."""
    matches = []
    for path in (Path(results_dir) / ".kuma" / "requests").glob("*.json"):
        try:
            record = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        if record.get("run_id") != run_id or record.get("request_type") != "judgment":
            continue
        request_id = record.get("client_request_id")
        matches.append({
            "client_request_id": request_id if isinstance(request_id, str)
                and _CLIENT_REQUEST_ID.fullmatch(request_id) else None,
            "request_status": record.get("status") if record.get("status") in {
                "prepared", "running", "succeeded", "failed"
            } else "unknown",
            "request_error_code": record.get("error_code") if isinstance(record.get("error_code"), str)
                and _PUBLIC_ID.fullmatch(record["error_code"]) else None,
            "request_retryable": record.get("error_retryable")
                if isinstance(record.get("error_retryable"), bool) else None,
            "updated_at": record.get("updated_at")
                if isinstance(record.get("updated_at"), (int, float)) else 0,
        })
    if not matches:
        return None
    latest = max(matches, key=lambda item: item["updated_at"])
    latest.pop("updated_at", None)
    return latest


def _case_id_from_saved_artifact(results_dir, run_id):
    """Recover the public Case ID when a replay SDK object omits its Case field."""
    path = Path(results_dir) / f"{run_id}-case.json"
    try:
        saved = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    case = saved.get("case") if isinstance(saved, Mapping) else None
    case_id = case.get("case_id") if isinstance(case, Mapping) else None
    return case_id if isinstance(case_id, str) and _PUBLIC_ID.fullmatch(case_id) else None


def _agent_artifact_provenance():
    """Return safe source/JAR fingerprints without recording local paths or secrets."""
    source_commit = os.environ.get("STUDYFORGE_GIT_COMMIT", "").strip().lower()
    if not _SOURCE_COMMIT.fullmatch(source_commit):
        source_commit = None

    jar_path = Path(os.environ.get("STUDYFORGE_EVAL_JAR", "/workspace/my-agent.jar"))
    jar_sha256 = None
    try:
        digest = hashlib.sha256()
        with jar_path.open("rb") as jar:
            for block in iter(lambda: jar.read(1024 * 1024), b""):
                digest.update(block)
        jar_sha256 = digest.hexdigest()
    except OSError:
        pass
    return {"source_commit": source_commit, "jar_sha256": jar_sha256}


def _original_difficulty_for_case(results_dir, case_id):
    """Return the generation difficulty from the first saved evaluation of a Case."""
    candidates = []
    for path in Path(results_dir).glob("*-evaluation.json"):
        try:
            record = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        if record.get("case_id") != case_id or record.get("replayed_from_run_id"):
            continue
        difficulty = record.get("requested_difficulty")
        if difficulty in _DIFFICULTIES:
            candidates.append((path.stat().st_mtime_ns, difficulty))
    return min(candidates)[1] if candidates else None


def write_evaluation_record(
    results_dir, run, *, judge_status, report=None, error=None, difficulty="D1",
    replayed_from_run_id=None,
):
    """Persist a compact outcome record without prompts, responses, or credentials."""
    case = getattr(run, "case", None)
    run_id = getattr(run, "run_id", None)
    case_id = getattr(case, "case_id", None)
    if not isinstance(run_id, str) or not _PUBLIC_ID.fullmatch(run_id):
        raise ValueError("KUMA returned an invalid Run identifier.")
    if not isinstance(case_id, str) or not _PUBLIC_ID.fullmatch(case_id):
        case_id = _case_id_from_saved_artifact(results_dir, run_id)
    if not isinstance(case_id, str) or not _PUBLIC_ID.fullmatch(case_id):
        raise ValueError("KUMA returned an invalid Case identifier.")

    completed_inputs = []
    for item in getattr(run, "history", ()):
        input_id = getattr(getattr(item, "test_input", None), "input_id", None)
        status = getattr(getattr(item, "submission", None), "status", None)
        if isinstance(input_id, str) and _PUBLIC_ID.fullmatch(input_id):
            completed_inputs.append({
                "input_id": input_id,
                "submission_status": status if status in {"completed", "failed", "timeout", "aborted"}
                    else "unknown",
            })

    judgment = {"status": judge_status}
    if report is not None:
        judgment["official_status"] = report.get("status")
        judgment["issue_count"] = len(report.get("issues", []))
        judgment["evidence_gap_count"] = len(report.get("evidence_gaps", []))
    if error is not None:
        judgment.update({
            "error_code": error.code if isinstance(error.code, str)
                and _PUBLIC_ID.fullmatch(error.code) else "kuma_error",
            "retryable": bool(error.retryable),
            "support_code": error.support_code if isinstance(error.support_code, str)
                and _PUBLIC_ID.fullmatch(error.support_code) else None,
            "request_id": error.request_id if isinstance(error.request_id, str)
                and _PUBLIC_ID.fullmatch(error.request_id) else None,
            "request": _safe_request_metadata(results_dir, run_id),
        })

    record = {
        "schema_version": "studyforge.kuma.evaluation.v2",
        "run_id": run_id,
        "case_id": case_id,
        "agent_artifact": _agent_artifact_provenance(),
        "requested_difficulty": difficulty,
        "sdk_run_state": str(getattr(run, "state", "unknown")),
        "completed_input_count": len(completed_inputs),
        "completed_inputs": completed_inputs,
        "judge": judgment,
    }
    if isinstance(replayed_from_run_id, str) and _PUBLIC_ID.fullmatch(replayed_from_run_id):
        record["replayed_from_run_id"] = replayed_from_run_id
    destination = Path(results_dir) / f"{run_id}-evaluation.json"
    temporary = destination.with_suffix(destination.suffix + ".tmp")
    temporary.write_text(json.dumps(record, indent=2), encoding="utf-8")
    temporary.replace(destination)
    return destination


def check_trace(item):
    """Check retained Evidence without printing bodies or claiming complete capture."""
    trace = to_json(item.submission)["extensions"].get("trace_evidence", {})
    spans = trace.get("spans", [])
    models = [span for span in spans if "model_content" in span]
    tools = [span for span in spans if "tool_content_status" in span]
    accepted = {"present", "redacted"}
    model_ok = any(
        all(
            span["model_content"].get(field, {}).get("status") in accepted
            for field in ("input", "output")
        )
        for span in models
    )
    tool_ok = any(
        all(
            span["tool_content_status"].get(field) in accepted
            for field in ("arguments", "result")
        )
        for span in tools
    )
    print("Trace spans/models/tools:", len(spans), len(models), len(tools))
    reasons = trace.get("reasons", [])
    print("Model input/output evidence:", "captured" if model_ok else "missing or partial")
    print("Executed-tool argument/result evidence:", "captured" if tool_ok else "missing or partial")
    print("Trace reasons:", reasons or "none reported")
    if not spans:
        print("Capture note: no Trace spans were retained; evaluation can continue.")
    if not model_ok:
        print("Capture note: model request/response observations are missing.")
    if not tool_ok:
        print("Capture note: executed-tool arguments/result are missing.")
    if reasons or trace.get("truncated") or trace.get("dropped_count", 0):
        print("Trace is partial; inspect the listed omissions before evaluation.")



def main():
    """Generate or replay and judge one Case in one Java session."""
    max_steps = int(os.environ.get("KUMA_MAX_STEPS", "3"))
    if not 1 <= max_steps <= 10:
        raise ValueError("KUMA_MAX_STEPS must be between 1 and 10")
    try:
        difficulty = resolve_difficulty(os.environ.get("KUMA_DIFFICULTY"))
    except ValueError as exc:
        print(f"KUMA run stopped before execution: {exc}")
        return 2
    results = Path("/results")
    case_path = os.environ.get("KUMA_CASE_PATH")
    try:
        replay_path = prepare_case_replay(
            case_path,
            results,
            os.environ.get("KUMA_REPLAY_JUDGE_CONFIRMED"),
        )
    except ReplayPreflightError as exc:
        print(f"Replay stopped before execution: {exc}")
        return 2
    if replay_path is None:
        try:
            budget = prepare_official_run()
        except OfficialRunPreflightError as exc:
            print(f"Official run stopped before execution: {exc}")
            return 2
        print(
            f"Official-run preflight passed: {budget['required']} credits "
            f"({budget['case_cost']} Case + {budget['judge_cost']} Judge); "
            f"{budget['available']} currently available."
        )
    replayed_from_run_id = replay_path.name.removesuffix("-case.json") if replay_path else None
    if replay_path:
        replay_case_id = _case_id_from_saved_artifact(results, replayed_from_run_id)
        difficulty = _original_difficulty_for_case(results, replay_case_id) if replay_case_id else None
        print("Replaying source Run:", replayed_from_run_id)
        print("Original Case difficulty:", difficulty or "not recorded")

    with OtlpTraceReceiver() as receiver:
        run_options = {
            "repo_path": "/workspace",
            "storage_path": results,
            "max_steps": max_steps,
            "track_files": True,
            "upload_diff": False,
            "save_local": True,
            "trace_evidence": receiver.capture,
        }
        if replay_path:
            # Replay the original official inputs without generating a new Case.
            run_options["case_path"] = str(replay_path)
            print("Mode: replaying the saved Case; no new Case generation requested")
        else:
            run_options["difficulty"] = difficulty
            run_options["agent_profile_path"] = "/workspace/requirement.md"
        try:
            run = create_run(**run_options)
        except KumaError as exc:
            print(f"KUMA could not start the Case ({exc.code}); no agent inputs were run.")
            if exc.support_code:
                print(f"KUMA support code: {exc.support_code}")
            return 2
        try:
            run.save_case(run.run_id + "-case.json")
            group = run.executed_strategy_group
            if group:
                print(
                    "Group:",
                    group["strategy_group_id"],
                    group["strategy_group_version"],
                )
            if replay_path is None:
                print("Requested difficulty:", difficulty)
            with JavaSession() as agent:
                while (case_input := run.get_input(full=True)) is not None:
                    with receiver.step() as settings:
                        output = agent.ask(case_input.payload, settings)
                    run.submit(output)
            report = to_json(run.report)
            path = results / (report["run_id"] + ".json")
            path.write_text(json.dumps(report, indent=2), encoding="utf-8")
            status_path = write_evaluation_record(
                results, run, judge_status="completed", report=report,
                difficulty=difficulty,
                replayed_from_run_id=replayed_from_run_id,
            )
            print("Report:", path.name)
            print("Evaluation record:", status_path.name)
            for item in run.history:
                check_trace(item)
            print("Run state:", run.state)
            print("Status:", report["status"])
            print("Issues:", len(report["issues"]))
            print("Evidence gaps:", len(report["evidence_gaps"]))
            print("Runtime warnings:", run.runtime_warnings)
            return 0
        except KumaError as exc:
            judge_status, label = classify_kuma_error(exc)
            judge_unavailable = judge_status == "unavailable"
            status_path = write_evaluation_record(
                results,
                run,
                judge_status=judge_status,
                error=exc,
                difficulty=difficulty,
                replayed_from_run_id=replayed_from_run_id,
            )
            print(f"{label} ({exc.code}); no Judge verdict was produced.")
            print(f"Completed inputs preserved: {len(run.history)}")
            print("Evaluation record:", status_path.name)
            if exc.support_code:
                print(f"KUMA support code: {exc.support_code}")
            if judge_unavailable:
                print(
                    "A later retry must replay the saved Case explicitly; "
                    "this runner will not retry or generate another Case automatically."
                )
            return 2
        finally:
            if run.state in {"ready", "input_delivered"}:
                run.cancel()


if __name__ == "__main__":
    sys.exit(main())
