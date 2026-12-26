# AltoClef source integration

This project builds a single Fabric mod jar for Minecraft 1.21.1 that contains
the customized Baritone code and the AltoClef 0.19 runtime. AltoClef's source
and license are included in `altoclef-port-staging/altoclef-modern-1.21.1/`.
The exact 1.21.1 runtime jar used by the merge task is included there as well.

## Build

Use JDK 21, then run from this directory:

```powershell
./gradlew.bat :fabric:mergeAltoClef --console=plain -Pminecraft_version=1.21.1 -Pavailable_loaders=fabric
```

The merged jar is written to
`fabric/build/libs/baritone-fabric-1.11.3-altoclef.jar`.

At runtime, `#longTask beat game` starts AltoClef's game progression task and
`#longTask stop` stops it.
