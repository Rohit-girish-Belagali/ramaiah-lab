# The throwaway container in which student programs are compiled and run on the server.
FROM ubuntu:24.04
RUN apt-get update \
 && apt-get install -y --no-install-recommends openjdk-17-jdk-headless python3 gcc g++ libc6-dev nodejs coreutils bash \
 && rm -rf /var/lib/apt/lists/*
USER 65534:65534
WORKDIR /work
