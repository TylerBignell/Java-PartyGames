# Copyright (c) 2026 Tyler Bignell
# Licensed under the MIT License - see LICENSE file for details

# Builds Party Games and runs the online version (the website), e.g. on Render.

# 1. Build: compile the Java code, and copy the other files the game reads (the phone page,
#    each game's phone.js, phone.css, logo.svg and screen.svg) next to it
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY src ./src
RUN mkdir out \
 && javac -d out $(find src -name "*.java" ! -name "*Test.java") \
 && cd src && find . -type f ! -name "*.java" -exec cp --parents {} ../out/ \;

# 2. Run: just the compiled game, on a small Java runtime
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/out ./out
# Render tells the program which port to use (PORT); 10000 is its usual one
EXPOSE 10000
# -Xss256k: small thread stacks, since every phone waiting for news uses a thread;
# MaxRAMPercentage: let Java use most of the (small) free server's memory
CMD ["java", "-Xss256k", "-XX:MaxRAMPercentage=75", "-cp", "out", "Main", "online"]
