# KrnlKT

Backend / Service Semantic Kernel (`Krnl`) for Kotlin / Android in the **ULTRST Armada** ecosystem.

## Responsibilities
- Explicit service lifecycle state machine (`uninitialized -> initializing -> ready -> starting -> running -> stopping -> stopped`)
- Deterministic invalid-transition errors
- Typed service operations & `ServiceRegistry`
- Built-in `TelemetryController` (`OFF`, `STANDARD`, `DETAILED`, `PROFILE`)

## Layering
`GutKT` -> `KrnlKT` -> `FrnlKT` -> `KloksKT` -> `FloksKT` -> `SkipoKT`.

## Build & Test
```bash
gradle test --no-daemon
```
