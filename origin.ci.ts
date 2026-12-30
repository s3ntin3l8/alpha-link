import { origin } from "@origin/ci";

origin({
  on: { pull_request: true, push: { branches: ["main"] } },
  jobs: {
    android: {
      name: "Android tests and APK",
      image: "cimg/android@sha256:df29e99c2a9b458ea2c01a6a0abf2f4edb4f55a75bcabe5a3e1835d1445d0f4a",
      platform: { cpu: 4, memory: "8Gi", disk: "32Gi" },
      timeout: "40m",
      // Check out the whole Android tree, including nested sources and the test script.
      inputs: ["**"],
      steps: ["bash android/scripts/test-and-apk.sh"],
    },
  },
});
