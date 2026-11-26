FROM eclipse-temurin:21-jre

WORKDIR /app

COPY build/install/backend/ ./

RUN groupadd --system app && useradd --system --gid app --home-dir /app app \
    && chown -R app:app /app

USER app

EXPOSE 8080

ENTRYPOINT ["./bin/backend"]
