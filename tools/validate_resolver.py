#!/usr/bin/env python3
"""Validate WorkTune resolver contracts against local APK files.

The validator intentionally keeps APKs and generated reports outside version
control. It mirrors the production resolver's exact string, return-type, and
parameter-shape checks without depending on obfuscated class or method names.
"""

from __future__ import annotations

import argparse
import gc
import hashlib
import json
import re
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Iterable

from androguard.core.apk import APK
from androguard.core.dex import DEX
from loguru import logger


logger.remove()

TARGET_PACKAGE = "com.tencent.wework"


@dataclass(frozen=True)
class FeatureContract:
    feature_id: str
    semantic_strings: tuple[str, ...]
    return_type: str
    parameter_types: tuple[str | None, ...]


FEATURES = (
    FeatureContract(
        "read_receipt_guard",
        ("doSendReceiptionAck", "doSendReceiptionAck invalide msg"),
        "boolean",
        (None,),
    ),
    FeatureContract(
        "checkin_photo_pipeline",
        ("CameraPostWaterMarkHelper", "6909e854:unknown"),
        "android.graphics.Bitmap",
        ("android.graphics.Bitmap", None),
    ),
)


PRIMITIVES = {
    "boolean": "Z",
    "byte": "B",
    "char": "C",
    "double": "D",
    "float": "F",
    "int": "I",
    "long": "J",
    "short": "S",
    "void": "V",
}


def java_type_to_descriptor(type_name: str) -> str:
    dimensions = 0
    while type_name.endswith("[]"):
        dimensions += 1
        type_name = type_name[:-2]
    base = PRIMITIVES.get(type_name, f"L{type_name.replace('.', '/')};")
    return "[" * dimensions + base


def parse_parameters(raw: str) -> tuple[str, ...]:
    parameters: list[str] = []
    index = 0
    while index < len(raw):
        start = index
        while raw[index] == "[":
            index += 1
        if raw[index] == "L":
            index = raw.index(";", index) + 1
        else:
            index += 1
        parameters.append(raw[start:index])
    return tuple(parameters)


def split_method_descriptor(descriptor: str) -> tuple[tuple[str, ...], str]:
    normalized = re.sub(r"\s+", "", descriptor)
    parameters, return_type = normalized[1:].split(")", 1)
    return parse_parameters(parameters), return_type


def method_shape_matches(method, contract: FeatureContract) -> bool:
    parameters, return_type = split_method_descriptor(method.get_descriptor())
    if return_type != java_type_to_descriptor(contract.return_type):
        return False
    if len(parameters) != len(contract.parameter_types):
        return False
    for actual, expected in zip(parameters, contract.parameter_types):
        if expected is not None and actual != java_type_to_descriptor(expected):
            return False
    return True


def string_operand(instruction) -> str | None:
    for operand in instruction.get_operands():
        if len(operand) >= 3 and isinstance(operand[-1], str):
            return operand[-1]
    return None


def method_strings(method) -> set[str]:
    values: set[str] = set()
    if method.get_code() is None:
        return values
    for instruction in method.get_instructions():
        if instruction.get_name().startswith("const-string"):
            value = string_operand(instruction)
            if value is not None:
                values.add(value)
    return values


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest().upper()


def validate_apk(path: Path) -> dict:
    apk = APK(str(path))
    candidates: dict[str, set[str]] = {
        contract.feature_id: set() for contract in FEATURES
    }
    dex_count = 0

    for raw_dex in apk.get_all_dex():
        dex_count += 1
        dex = DEX(raw_dex)
        dex_strings = {str(value) for value in dex.get_strings()}
        relevant = tuple(
            contract
            for contract in FEATURES
            if set(contract.semantic_strings).issubset(dex_strings)
        )
        if not relevant:
            continue

        for class_def in dex.get_classes():
            class_name = class_def.get_name()
            for method in class_def.get_methods():
                possible = tuple(
                    contract
                    for contract in relevant
                    if method_shape_matches(method, contract)
                )
                if not possible:
                    continue
                strings = method_strings(method)
                for contract in possible:
                    if set(contract.semantic_strings).issubset(strings):
                        method_descriptor = re.sub(
                            r"\s+", "", method.get_descriptor()
                        )
                        candidates[contract.feature_id].add(
                            f"{class_name}->{method.get_name()}{method_descriptor}"
                        )

    feature_results = []
    for contract in FEATURES:
        matches = sorted(candidates[contract.feature_id])
        feature_results.append(
            {
                "feature": contract.feature_id,
                "status": "unique" if len(matches) == 1 else (
                    "not_found" if not matches else "ambiguous"
                ),
                "candidate_count": len(matches),
                "candidates": matches,
            }
        )

    package_name = apk.get_package()
    return {
        "file": path.name,
        "sha256": sha256(path),
        "package": package_name,
        "package_matches": package_name == TARGET_PACKAGE,
        "version_name": apk.get_androidversion_name(),
        "version_code": apk.get_androidversion_code(),
        "dex_count": dex_count,
        "features": feature_results,
    }


def all_unique(reports: Iterable[dict]) -> bool:
    return all(
        feature["status"] == "unique"
        for report in reports
        for feature in report["features"]
    )


def all_valid(reports: Iterable[dict]) -> bool:
    reports = tuple(reports)
    return all(report["package_matches"] for report in reports) and all_unique(reports)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apks", nargs="+", type=Path)
    parser.add_argument("--output", type=Path)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    missing = [str(path) for path in args.apks if not path.is_file()]
    if missing:
        raise SystemExit("APK not found: " + ", ".join(missing))

    reports = []
    for path in args.apks:
        print(f"Scanning {path.name}...", file=sys.stderr, flush=True)
        reports.append(validate_apk(path.resolve()))
        gc.collect()

    result = {
        "schema": 1,
        "target_package": TARGET_PACKAGE,
        "contract_count": len(FEATURES),
        "all_unique": all_unique(reports),
        "all_valid": all_valid(reports),
        "apks": reports,
    }
    serialized = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.output is not None:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(serialized, encoding="utf-8")
    print(serialized, end="")
    return 0 if result["all_valid"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
