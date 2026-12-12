FROM python:3.13-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /src

RUN apt-get update && apt-get install -y --no-install-recommends build-essential g++ \
    && rm -rf /var/lib/apt/lists/* \
    && addgroup --system app && adduser --system --ingroup app app

COPY apps/ml-service/requirements.txt /src/apps/ml-service/requirements.txt
RUN pip install -r /src/apps/ml-service/requirements.txt

# Training and inference use the same checked-in generator, schema and model wrapper.
COPY ml /src/ml
COPY apps/ml-service/app /src/apps/ml-service/app
RUN python /src/ml/training/prepare_artifacts.py \
      --artifact-dir /app/artifacts \
      --work-dir /tmp/netsentinel-ml-build \
      --results-md /tmp/netsentinel-ml-build/evaluation.md \
      --results-json /tmp/netsentinel-ml-build/evaluation.json \
    && rm -rf /tmp/netsentinel-ml-build

WORKDIR /app
COPY apps/ml-service/app /app/app
RUN chown -R root:root /app/artifacts \
    && chmod -R a-w /app/artifacts \
    && chown -R app:app /app/app

USER app
EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/api/v1/ready', timeout=3).read()" || exit 1

CMD ["python", "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
