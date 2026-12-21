# Tech Stack Requirements

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

## 1. Overview

| Area | Language | Framework / library |
|------|----------|---------------------|
| Backend services | Java (latest LTS) | Quarkus, built with Maven |
| GUI (when needed) | TypeScript | Vue + [FK Designsystem](https://github.com/Forsakringskassan/designsystem) |

## 2. Backend

- **TS-BE-01** Backend services MUST be written in Java, using the latest LTS
  release (currently Java 25).
- **TS-BE-02** When a new Java LTS is released, services SHOULD move to it
  within a reasonable time (see Q2).
- **TS-BE-03** Backend services MUST be built on Quarkus.
- **TS-BE-04** Quarkus versions SHOULD follow a supported release stream that
  is compatible with the chosen Java LTS.
- **TS-BE-05** Backend services MUST use Maven as the build tool. Gradle MUST
  NOT be used.
- **TS-BE-06** Each service SHOULD include the Maven Wrapper (`mvnw`) so that
  builds do not depend on a locally installed Maven version.

## 3. GUI

- **TS-UI-01** Building a GUI is optional. If one is built, it MUST use Vue.
- **TS-UI-02** GUIs MUST use the Försäkringskassan design system
  (<https://github.com/Forsakringskassan/designsystem>) for components,
  styling and layout.
- **TS-UI-03** Custom components SHOULD only be written when the design system
  has no suitable component, and MUST then follow its look and behaviour.
- **TS-UI-04** GUI code MUST be written in TypeScript, not plain JavaScript.

## 4. Open questions

- **Q1** How quickly must services move to a new Java LTS after its release?
