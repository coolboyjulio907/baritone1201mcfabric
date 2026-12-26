import json
import sys
import zipfile
from pathlib import Path


base_path, alto_path, output_path = map(Path, sys.argv[1:4])
output_path.parent.mkdir(parents=True, exist_ok=True)

with zipfile.ZipFile(base_path) as base, zipfile.ZipFile(alto_path) as alto:
    base_entries = {entry.filename: entry for entry in base.infolist()}
    alto_names = set(alto.namelist())
    metadata = json.loads(base.read("fabric.mod.json"))
    alto_metadata = json.loads(alto.read("fabric.mod.json"))
    metadata["environment"] = "client"

    entrypoints = metadata.setdefault("entrypoints", {})
    main = entrypoints.setdefault("main", [])
    alto_entrypoints = alto_metadata.get("entrypoints", {}).get("main", [])
    for entrypoint in alto_entrypoints:
        if entrypoint not in main:
            main.append(entrypoint)

    mixins = metadata.setdefault("mixins", [])
    for mixin_config in alto_metadata.get("mixins", []):
        if mixin_config not in mixins:
            mixins.append(mixin_config)

    nested_jars = metadata.setdefault("jars", [])
    dropped_baritone = None
    for nested in alto_metadata.get("jars", []):
        nested_file = nested["file"]
        if "/baritone-unoptimized-fabric-" in nested_file:
            dropped_baritone = nested_file
            continue
        if nested not in nested_jars:
            nested_jars.append(nested)

    metadata_payload = (json.dumps(metadata, indent=2) + "\n").encode("utf-8")
    if dropped_baritone and dropped_baritone not in alto_names:
        raise RuntimeError("AltoClef jar metadata lists a missing Baritone jar")
    if "baritone/altoclef/AltoClefSettings.class" not in base_entries:
        raise RuntimeError("Baritone must compile its AltoClef compatibility settings before merging")
    added = {}
    for entry in alto.infolist():
        name = entry.filename
        if name == "fabric.mod.json" or name == dropped_baritone:
            continue
        if name.startswith("META-INF/jars/") and name not in {item["file"] for item in alto_metadata.get("jars", [])}:
            continue
        if name not in base_entries:
            added[name] = (entry, alto.read(name))

    with zipfile.ZipFile(output_path, "w", zipfile.ZIP_DEFLATED) as merged:
        for name, entry in base_entries.items():
            if name == "fabric.mod.json":
                merged.writestr(name, metadata_payload)
            else:
                merged.writestr(entry, base.read(name))
        for name, (entry, payload) in added.items():
            merged.writestr(entry, payload)

print(f"Merged AltoClef into {output_path}")
