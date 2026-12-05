"""Import the PNG payloads in Android's TABELA_FOTO.zip into an asset catalog."""

import base64
import json
import re
import sys
import zipfile
from pathlib import Path


def main(source: Path, destination: Path) -> None:
    filename = re.compile(r"(?:.*/)?(\d+)\.svg$", re.IGNORECASE)
    payload = re.compile(
        rb"(?:href|xlink:href)\s*=\s*['\"]data:image/png;base64,([^'\"]+)['\"]",
        re.IGNORECASE | re.DOTALL,
    )
    imported = 0
    with zipfile.ZipFile(source) as archive:
        for name in archive.namelist():
            match = filename.fullmatch(name)
            if match is None:
                continue
            encoded = payload.search(archive.read(name))
            if encoded is None:
                continue
            code = match.group(1)
            data = base64.b64decode(encoded.group(1))
            if not data.startswith(b"\x89PNG\r\n\x1a\n"):
                raise ValueError(f"Invalid PNG in {name}")
            folder = destination / f"traffic_sign_{code}.imageset"
            folder.mkdir(parents=True, exist_ok=True)
            image_name = f"traffic_sign_{code}.png"
            (folder / image_name).write_bytes(data)
            (folder / "Contents.json").write_text(
                json.dumps(
                    {"images": [{"filename": image_name, "idiom": "universal"}],
                     "info": {"author": "xcode", "version": 1}},
                    indent=2,
                ) + "\n"
            )
            imported += 1
    print(f"Imported {imported} traffic signs")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: import_android_traffic_signs.py ZIP ASSET_CATALOG_FOLDER")
    main(Path(sys.argv[1]), Path(sys.argv[2]))
