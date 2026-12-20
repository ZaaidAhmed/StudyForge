FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends python3-venv \
    && rm -rf /var/lib/apt/lists/*
RUN python3 -m venv /opt/runner
ENV PATH="/opt/runner/bin:${PATH}"
WORKDIR /lesson
COPY requirements.txt ./
RUN python -m pip install --no-cache-dir -r requirements.txt
COPY evaluate.py preflight.py java_session.py ./
COPY requirement.md /workspace/requirement.md
COPY my-agent.jar /workspace/my-agent.jar
COPY evaluation-materials/ /workspace/evaluation-materials/
ENV OTEL_TRACES_EXPORTER=otlp OTEL_METRICS_EXPORTER=none OTEL_LOGS_EXPORTER=none
ENV PYTHONUNBUFFERED=1
CMD ["python", "evaluate.py"]
