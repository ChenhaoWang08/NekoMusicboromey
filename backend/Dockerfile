# =========================
# 前端构建阶段
# =========================
FROM node:22-bookworm-slim AS frontend

ARG NEKO_WEB_VERSION=dev
ENV NEKO_WEB_VERSION=${NEKO_WEB_VERSION}

WORKDIR /frontend

COPY frontend/package.json ./
# 镜像自带的 npm 10.9.x 在解析当前依赖的 peer 树时会触发 edgesOut 崩溃。
RUN npm install -g npm@11.19.1 \
    && npm install --no-audit --no-fund

COPY frontend ./
RUN npm run build -- --outDir /site


# =========================
# Harmony V4 推理环境
# =========================
FROM python:3.12-slim-bookworm AS separation

ENV TORCH_HOME=/opt/neko/torch-cache \
    HF_HOME=/opt/neko/hf-cache

RUN python -m venv /opt/neko/venv \
    && /opt/neko/venv/bin/pip install --no-cache-dir --upgrade pip \
    && /opt/neko/venv/bin/pip install --no-cache-dir \
        --index-url https://download.pytorch.org/whl/cpu \
        torch==2.6.0+cpu torchaudio==2.6.0+cpu \
    && /opt/neko/venv/bin/pip install --no-cache-dir \
        demucs==4.0.1 soundfile==0.14.0 numpy==2.5.5 scipy==1.18.1 \
        audio-separator==0.49.2 rotary-embedding-torch==0.6.5 \
        PyYAML==6.0.5 einops==0.8.2 \
    && /opt/neko/venv/bin/python -c \
        "from demucs.pretrained import get_model; get_model('htdemucs')"


# =========================
# Rust 声纹引擎构建阶段
# =========================
FROM rust:1.100-bookworm AS recognition
WORKDIR /recognition
COPY backend/native/recognition/Cargo.toml backend/native/recognition/Cargo.lock ./
COPY backend/native/recognition/src ./src
RUN cargo test --locked --offline && cargo build --release --locked --offline

# =========================
# 构建阶段
# =========================
FROM maven:3.10.0-eclipse-temurin-27 AS builder

WORKDIR /build

RUN apt-get update \
    && apt-get install -y --no-install-recommends build-essential ca-certificates cmake curl xz-utils \
    && rm -rf /var/lib/apt/lists/*

COPY backend/pom.xml .
COPY backend/scripts ./scripts
COPY backend/native ./native
COPY --from=recognition /recognition/target/release/libneko_recognition.so /build/rust/libneko_recognition.so
COPY backend/src ./src
COPY --from=frontend /site ./src/main/resources/site
ENV NEKO_RECOGNITION_PREBUILT=/build/rust/libneko_recognition.so

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B clean package -DskipTests -Dneko.frontend.skip=true


# =========================
# JDK 下载阶段
# =========================
# Azul 尚未发布 Zulu 27.30.107 的可拉取制品，暂固定到已包含 OpenJDK 27.0.1
# 及后续紧急安全修复的 Liberica 27.0.1.0.2+5；Zulu 发布后可替换此阶段。
FROM debian:13-slim AS jdk

ARG LIBERICA_VERSION=27.0.1.0.2+5
ARG LIBERICA_SHA256=5a1f69d9997c15769e9408a26e511110ce599977c927e57d7c8bfa928a64b4a1

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && JDK_FILE="bellsoft-jdk${LIBERICA_VERSION}-linux-amd64-lite.tar.gz" \
    && (curl -fL --http1.1 --retry 10 --retry-all-errors --retry-delay 5 \
            --connect-timeout 30 --speed-limit 1024 --speed-time 30 -C - \
            "https://download.bell-sw.com/java/${LIBERICA_VERSION}/${JDK_FILE}" \
            -o /tmp/jdk.tar.gz \
        || { rm -f /tmp/jdk.tar.gz; \
             curl -fL --http1.1 --retry 10 --retry-all-errors --retry-delay 5 \
                 --connect-timeout 30 --speed-limit 1024 --speed-time 30 -C - \
                 "https://github.com/bell-sw/Liberica/releases/download/${LIBERICA_VERSION}/${JDK_FILE}" \
                 -o /tmp/jdk.tar.gz; }) \
    && echo "${LIBERICA_SHA256}  /tmp/jdk.tar.gz" | sha256sum -c - \
    && mkdir -p /opt/java \
    && tar -xzf /tmp/jdk.tar.gz -C /opt/java --strip-components=1 \
    && rm /tmp/jdk.tar.gz \
    && /opt/java/bin/java -version 2>&1 | grep -F '27.0.1.0.2'


# =========================
# 运行阶段
# =========================
FROM debian:13-slim

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates ffmpeg libgomp1 libsndfile1 libstdc++6 python3 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=jdk /opt/java /opt/java
COPY --from=builder /build/target/backend-1.0-SNAPSHOT.jar /opt/neko/backend.jar
COPY --from=builder /build/src/main/resources/python/harmony_v4 /opt/neko/harmony_v4
COPY --from=separation /usr/local /opt/neko/python312
COPY --from=separation /opt/neko/venv /opt/neko/venv
COPY --from=separation /opt/neko/torch-cache /opt/neko/torch-cache
COPY backend/docker-entrypoint.sh /usr/local/bin/neko-entrypoint.sh
RUN set -eux; \
    chmod 0755 /usr/local/bin/neko-entrypoint.sh; \
    sed -i 's#^home = .*#home = /opt/neko/python312/bin#' /opt/neko/venv/pyvenv.cfg; \
    ln -sfn /opt/neko/python312/bin/python3.12 /opt/neko/venv/bin/python; \
    ln -sfn python /opt/neko/venv/bin/python3; \
    ln -sfn python /opt/neko/venv/bin/python3.12; \
    grep -IlZ '^#!.*python' /opt/neko/venv/bin/* | xargs -0 -r sed -i '1s|^#!.*|#!/opt/neko/venv/bin/python|'; \
    mkdir -p /opt/neko/harmony_v4/weights; \
    chmod a-w /opt/neko/harmony_v4/*.py

ENV PATH="/opt/neko/venv/bin:/opt/java/bin:${PATH}" \
    TORCH_HOME=/opt/neko/torch-cache \
    HF_HOME=/opt/neko/hf-cache \
    HF_HUB_OFFLINE=1

EXPOSE 65535

ENV JAVA_HOME=/opt/java \
    LANG=C.UTF-8 \
    LANGUAGE=C.UTF-8 \
    LC_ALL=C.UTF-8

# JVM 参数集中在 docker-entrypoint.sh，入口会优先使用 NEKO_JAR_PATH。
# 这样把生产目录挂载到 /app 时不会覆盖镜像内置 JAR，也能直接运行目录中的
# backend-1.0-SNAPSHOT.jar。
ENTRYPOINT ["/usr/local/bin/neko-entrypoint.sh"]
