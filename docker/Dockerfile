# Build and test environment: JDK 21 and what the Android command line tools and the emulator need.
# The Android SDK itself is not in the image: tools/build.sh installs it into a cache folder.
FROM eclipse-temurin:21-jdk-noble
RUN apt-get update && apt-get install -y --no-install-recommends unzip git \
      libpulse0 libnss3 libnspr4 libx11-6 libx11-xcb1 libxcb1 libxcomposite1 libxcursor1 libxdamage1 libxext6 \
      libxi6 libxtst6 libxkbfile1 libasound2t64 libgl1 libdrm2 libxkbcommon0 libbsd0 \
    && rm -rf /var/lib/apt/lists/*
