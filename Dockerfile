# Three images from one file:
#   app   API + web pages only; genome indexes are mounted at /data (docker compose).
#   demo  (default) app with E. coli and human chr21 built in: FASTA downloaded from NCBI
#         and checked against data/genomes.yaml, indexes built here. Runs anywhere:
#         docker run -p 8080:8080 <image>, then open http://localhost:8080
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
COPY core ./core
COPY api ./api
COPY cli ./cli
COPY frontend ./frontend
COPY results ./results
RUN chmod +x gradlew && ./gradlew :api:bootJar :cli:installDist --no-daemon

FROM eclipse-temurin:17-jre AS app
WORKDIR /app
COPY --from=build /app/api/build/libs/*.jar app.jar
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
# Most hosts set PORT; the heap stays within a small container's memory (indexes are mapped off-heap)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM build AS data
COPY data/genomes.yaml ./data/genomes.yaml
COPY scripts/fetch-genomes.sh ./scripts/fetch-genomes.sh
RUN bash scripts/fetch-genomes.sh \
 && awk '/id:/ {id=$NF} /accession:/ {print id, $NF}' data/genomes.yaml | while read -r id acc; do \
      JAVA_OPTS=-Xmx2g cli/build/install/genomescan/bin/genomescan index data/genomes/$acc.fasta data/indexes/$id || exit 1; \
    done

FROM app AS demo
COPY --from=data /app/data/indexes /data/indexes
COPY --from=data /app/data/genomes /data/genomes
ENV GENOMESCAN_GENOMES_DIR=/data/indexes GENOMESCAN_FASTA_DIR=/data/genomes
