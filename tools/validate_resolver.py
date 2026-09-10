#!/usr/bin/env python3
"""Validate WorkTune semantic resolver contracts against local APK files.

The validator mirrors the production resolver without storing version-specific
or obfuscated names. It uses semantic strings, signatures, call chains, numeric
constants, fields and class hierarchy. APKs and reports stay outside git.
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

from loguru import logger

logger.remove()

from androguard.core.apk import APK  # noqa: E402
from androguard.core.dex import DEX  # noqa: E402


TARGET_PACKAGE = "com.tencent.wework"
BITMAP = "Landroid/graphics/Bitmap;"
MESSAGE = "Lcom/tencent/wework/foundation/model/Message;"
PB_MESSAGE = "Lcom/tencent/wework/foundation/model/pb/WwMessage$Message;"
CONVERSATION_SERVICE = "Lcom/tencent/wework/foundation/logic/ConversationService;"
MESSAGE_ITEM_VIEW = "Lcom/tencent/wework/msg/views/MessageListBaseItemView;"
MESSAGE_OBSERVER = "Lcom/tencent/wework/foundation/observer/IMessageObserver;"
NAME_CARD_API = "Lcom/tencent/wework/namecard/api/INameCard;"

SEMANTIC_GROUPS = {
    "photo": {"CameraPostWaterMarkHelper", "6909e854:unknown"},
    "receipt_primary": {
        "doSendReceiptionAck",
        "doSendReceiptionAck invalide msg",
    },
    "receipt_orchestrator": {
        "sendReceiptionAck",
        "isRevoked",
        "isExpired",
    },
}
VOICE_NUMBERS = {13, 36, 147, 154}


@dataclass(frozen=True)
class MethodRecord:
    descriptor: str
    owner: str
    name: str
    parameters: tuple[str, ...]
    returns: str
    access: str
    strings: frozenset[str]
    calls: tuple[str, ...]
    fields: tuple[tuple[str, str], ...]
    numbers: frozenset[int]

    @property
    def is_static(self) -> bool:
        return "static" in self.access.split()


@dataclass(frozen=True)
class ClassRecord:
    descriptor: str
    superclass: str
    interfaces: tuple[str, ...]
    field_types: tuple[str, ...]
    method_count: int

    @property
    def field_count(self) -> int:
        return len(self.field_types)


def normalize(value: str) -> str:
    return re.sub(r"\s+", "", value)


def parse_parameters(raw: str) -> tuple[str, ...]:
    parameters: list[str] = []
    index = 0
    while index < len(raw):
        start = index
        while index < len(raw) and raw[index] == "[":
            index += 1
        if index >= len(raw):
            raise ValueError(f"Invalid descriptor parameters: {raw}")
        if raw[index] == "L":
            index = raw.index(";", index) + 1
        else:
            index += 1
        parameters.append(raw[start:index])
    return tuple(parameters)


def split_prototype(prototype: str) -> tuple[tuple[str, ...], str]:
    normalized = normalize(prototype)
    parameters, returns = normalized[1:].split(")", 1)
    return parse_parameters(parameters), returns


def split_method_reference(reference: str) -> tuple[str, str, tuple[str, ...], str]:
    normalized = normalize(reference)
    owner, member = normalized.split("->", 1)
    name, prototype = member.split("(", 1)
    parameters, returns = split_prototype("(" + prototype)
    return owner, name, parameters, returns


def reference_operand(instruction) -> str | None:
    for operand in reversed(instruction.get_operands()):
        if not operand:
            continue
        value = operand[-1]
        if isinstance(value, str) and "->" in value:
            return value
    return None


def string_operand(instruction) -> str | None:
    for operand in instruction.get_operands():
        if len(operand) >= 3 and isinstance(operand[-1], str):
            return operand[-1]
    return None


def method_strings(method) -> frozenset[str]:
    values: set[str] = set()
    if method.get_code() is None:
        return frozenset()
    for instruction in method.get_instructions():
        if instruction.get_name().startswith("const-string"):
            value = string_operand(instruction)
            if value is not None:
                values.add(value)
    return frozenset(values)


def method_record(owner: str, method, strings: frozenset[str] | None = None) -> MethodRecord:
    parameters, returns = split_prototype(method.get_descriptor())
    calls: list[str] = []
    fields: list[tuple[str, str]] = []
    numbers: set[int] = set()
    if method.get_code() is not None:
        for instruction in method.get_instructions():
            instruction_name = instruction.get_name()
            if instruction_name.startswith("invoke"):
                reference = reference_operand(instruction)
                if reference is not None and "(" in reference:
                    calls.append(normalize(reference))
            elif instruction_name.startswith(("iget", "sget")):
                reference = reference_operand(instruction)
                if reference is not None:
                    match = re.match(r"^(L[^;]+;)->\S+\s+(.+)$", reference)
                    if match:
                        fields.append((match.group(1), normalize(match.group(2))))
            elif instruction_name.startswith("const") and not instruction_name.startswith(
                "const-string"
            ):
                match = re.search(r",\s*(-?(?:0x[0-9a-fA-F]+|\d+))$", instruction.get_output())
                if match:
                    numbers.add(int(match.group(1), 0))
    name = method.get_name()
    prototype = normalize(method.get_descriptor())
    return MethodRecord(
        descriptor=f"{owner}->{name}{prototype}",
        owner=owner,
        name=name,
        parameters=parameters,
        returns=returns,
        access=method.get_access_flags_string(),
        strings=strings if strings is not None else method_strings(method),
        calls=tuple(calls),
        fields=tuple(fields),
        numbers=frozenset(numbers),
    )


def class_record(class_def) -> ClassRecord:
    return ClassRecord(
        descriptor=class_def.get_name(),
        superclass=class_def.get_superclassname(),
        interfaces=tuple(class_def.get_interfaces()),
        field_types=tuple(normalize(field.get_descriptor()) for field in class_def.get_fields()),
        method_count=len(class_def.get_methods()),
    )


def shape(
    method: MethodRecord,
    returns: str,
    parameters: tuple[str | None, ...],
    is_static: bool | None,
) -> bool:
    if method.returns != returns or len(method.parameters) != len(parameters):
        return False
    if is_static is not None and method.is_static != is_static:
        return False
    return all(
        expected is None or expected == actual
        for actual, expected in zip(method.parameters, parameters)
    )


def reference_shape(
    reference: str,
    owner: str | None,
    name: str | None,
    returns: str,
    parameters: tuple[str | None, ...],
) -> bool:
    try:
        actual_owner, actual_name, actual_parameters, actual_returns = (
            split_method_reference(reference)
        )
    except ValueError:
        return False
    return (
        (owner is None or owner == actual_owner)
        and (name is None or name == actual_name)
        and actual_returns == returns
        and len(actual_parameters) == len(parameters)
        and all(
            expected is None or expected == actual
            for actual, expected in zip(actual_parameters, parameters)
        )
    )


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest().upper()


def scan_first_pass(apk: APK) -> tuple[dict[str, MethodRecord], dict[str, ClassRecord]]:
    methods: dict[str, MethodRecord] = {}
    classes: dict[str, ClassRecord] = {}
    all_anchors = set().union(*SEMANTIC_GROUPS.values())
    for raw_dex in apk.get_all_dex():
        dex = DEX(raw_dex)
        dex_has_anchor = bool(all_anchors.intersection(map(str, dex.get_strings())))
        for class_def in dex.get_classes():
            owner = class_def.get_name()
            is_view = owner == MESSAGE_ITEM_VIEW
            if is_view:
                classes[owner] = class_record(class_def)
            if not dex_has_anchor and not is_view:
                continue
            for method in class_def.get_methods():
                parameters, returns = split_prototype(method.get_descriptor())
                if is_view and (
                    (
                        method.get_name() == "getMessageItem"
                        and not parameters
                        and returns.startswith("L")
                    )
                    or (len(parameters) == 2 and returns == "V")
                ):
                    record = method_record(owner, method)
                    methods[record.descriptor] = record
                    continue
                if not dex_has_anchor:
                    continue
                strings = method_strings(method)
                if all_anchors.intersection(strings):
                    record = method_record(owner, method, strings)
                    methods[record.descriptor] = record
    return methods, classes


def target_class_names(first_methods: Iterable[MethodRecord]) -> set[str]:
    methods = tuple(first_methods)
    targets = {MESSAGE_ITEM_VIEW}
    for method in methods:
        if SEMANTIC_GROUPS["photo"].issubset(method.strings) and len(method.parameters) == 2:
            parameter = method.parameters[1]
            if parameter.startswith("L"):
                targets.add(parameter)
        if method.owner == MESSAGE_ITEM_VIEW and method.name == "getMessageItem":
            targets.add(method.returns)
        if (
            SEMANTIC_GROUPS["receipt_primary"].issubset(method.strings)
            or SEMANTIC_GROUPS["receipt_orchestrator"].issubset(method.strings)
        ):
            targets.add(method.owner)
            for call in method.calls:
                try:
                    owner, _, _, _ = split_method_reference(call)
                    targets.add(owner)
                except ValueError:
                    pass
    return targets


def scan_target_classes(
    apk: APK, target_classes: set[str]
) -> tuple[dict[str, MethodRecord], dict[str, ClassRecord], int]:
    methods: dict[str, MethodRecord] = {}
    classes: dict[str, ClassRecord] = {}
    dex_count = 0
    for raw_dex in apk.get_all_dex():
        dex_count += 1
        dex = DEX(raw_dex)
        for class_def in dex.get_classes():
            owner = class_def.get_name()
            if owner not in target_classes:
                continue
            classes[owner] = class_record(class_def)
            for method in class_def.get_methods():
                record = method_record(owner, method)
                methods[record.descriptor] = record
    return methods, classes, dex_count


def call_record(call: str, methods: dict[str, MethodRecord]) -> MethodRecord | None:
    return methods.get(normalize(call))


def receipt_chains(
    methods: dict[str, MethodRecord], classes: dict[str, ClassRecord]
) -> list[dict[str, str]]:
    primary_candidates: list[tuple[MethodRecord, str]] = []
    for method in methods.values():
        owner = classes.get(method.owner)
        if (
            not SEMANTIC_GROUPS["receipt_primary"].issubset(method.strings)
            or not shape(method, "Z", (MESSAGE,), False)
            or owner is None
            or owner.method_count < 300
            or owner.field_count < 20
            or "Landroid/os/Handler$Callback;" not in owner.interfaces
        ):
            continue
        ack_calls = [
            call
            for call in method.calls
            if reference_shape(
                call,
                CONVERSATION_SERVICE,
                "SendAck",
                "V",
                (MESSAGE,),
            )
        ]
        if len(set(ack_calls)) == 1:
            primary_candidates.append((method, ack_calls[0]))

    results: list[dict[str, str]] = []
    for orchestrator in methods.values():
        if not SEMANTIC_GROUPS["receipt_orchestrator"].issubset(
            orchestrator.strings
        ) or not shape(orchestrator, "Z", (MESSAGE,), False):
            continue
        for primary, ack in primary_candidates:
            if (
                primary.owner == orchestrator.owner
                and primary.descriptor in orchestrator.calls
            ):
                results.append(
                    {
                        "primary": primary.descriptor,
                        "orchestrator": orchestrator.descriptor,
                        "ack_dispatch": ack,
                    }
                )
    return unique_candidates(results)


def anti_chains(
    receipt: Iterable[dict[str, str]],
    methods: dict[str, MethodRecord],
    classes: dict[str, ClassRecord],
) -> list[dict[str, str]]:
    results: list[dict[str, str]] = []
    for receipt_candidate in receipt:
        orchestrator = methods[receipt_candidate["orchestrator"]]
        for call in orchestrator.calls:
            message_predicate = call_record(call, methods)
            if message_predicate is None or not shape(
                message_predicate, "Z", (MESSAGE,), True
            ):
                continue
            owner = classes.get(message_predicate.owner)
            if (
                owner is None
                or not owner.superclass
                or not owner.interfaces
                or not 1 <= owner.field_count <= 5
                or not 8 <= owner.method_count <= 40
            ):
                continue
            if not any(
                reference_shape(
                    nested,
                    MESSAGE,
                    "getInfo",
                    PB_MESSAGE,
                    (),
                )
                for nested in message_predicate.calls
            ):
                continue
            for nested in message_predicate.calls:
                protobuf = call_record(nested, methods)
                if (
                    protobuf is None
                    or protobuf.owner != message_predicate.owner
                    or not shape(protobuf, "Z", (PB_MESSAGE,), True)
                    or (PB_MESSAGE, "I") not in protobuf.fields
                    or not any(
                        reference_shape(
                            child,
                            protobuf.owner,
                            None,
                            "Z",
                            ("I",),
                        )
                        for child in protobuf.calls
                    )
                ):
                    continue
                for instance in methods.values():
                    if (
                        instance.owner != protobuf.owner
                        or not shape(instance, "Z", (), False)
                        or protobuf.descriptor not in instance.calls
                        or 1 not in instance.numbers
                    ):
                        continue
                    pb_calls = sum(
                        reference_shape(
                            child,
                            protobuf.owner,
                            None,
                            "Z",
                            (PB_MESSAGE,),
                        )
                        for child in instance.calls
                    )
                    int_predicate = any(
                        reference_shape(
                            child,
                            protobuf.owner,
                            None,
                            "Z",
                            ("I",),
                        )
                        for child in instance.calls
                    )
                    if pb_calls >= 2 and int_predicate:
                        results.append(
                            {
                                "message_predicate": message_predicate.descriptor,
                                "protobuf_predicate": protobuf.descriptor,
                                "instance_predicate": instance.descriptor,
                            }
                        )
    return unique_candidates(results)


def photo_candidates(
    methods: dict[str, MethodRecord], classes: dict[str, ClassRecord]
) -> list[dict[str, str]]:
    results: list[dict[str, str]] = []
    for method in methods.values():
        if not SEMANTIC_GROUPS["photo"].issubset(method.strings) or not shape(
            method, BITMAP, (BITMAP, None), True
        ):
            continue
        calls_decode = any(
            reference_shape(
                call,
                "Landroid/graphics/BitmapFactory;",
                "decodeFile",
                BITMAP,
                ("Ljava/lang/String;",),
            )
            for call in method.calls
        )
        calls_width = any(
            reference_shape(
                call, BITMAP, "getWidth", "I", ()
            )
            for call in method.calls
        )
        calls_height = any(
            reference_shape(
                call, BITMAP, "getHeight", "I", ()
            )
            for call in method.calls
        )
        parameter = classes.get(method.parameters[1])
        if (
            calls_decode
            and calls_width
            and calls_height
            and parameter is not None
            and parameter.field_types.count(BITMAP) >= 1
            and parameter.field_types.count("Ljava/lang/String;") >= 1
            and parameter.field_types.count("I") >= 3
        ):
            results.append({"pipeline": method.descriptor})
    return unique_candidates(results)


def voice_candidates(
    anti: Iterable[dict[str, str]],
    methods: dict[str, MethodRecord],
    classes: dict[str, ClassRecord],
) -> list[dict[str, str]]:
    view_methods = [
        method for method in methods.values() if method.owner == MESSAGE_ITEM_VIEW
    ]
    getters = [
        method
        for method in view_methods
        if method.name == "getMessageItem"
        and shape(method, method.returns, (), False)
        and method.returns.startswith("L")
    ]
    results: list[dict[str, str]] = []
    for anti_candidate in anti:
        revoke_state = anti_candidate["instance_predicate"]
        for getter in getters:
            voice_class = classes.get(getter.returns)
            if (
                voice_class is None
                or not voice_class.superclass
                or MESSAGE_OBSERVER not in voice_class.interfaces
                or not 60 <= voice_class.field_count <= 160
                or not 500 <= voice_class.method_count <= 900
            ):
                continue
            binder = any(
                shape(method, "V", (None, voice_class.descriptor), False)
                and sum(
                    split_method_reference(call)[0] == voice_class.descriptor
                    for call in method.calls
                    if "->" in call and "(" in call
                )
                >= 2
                for method in view_methods
            )
            if not binder:
                continue
            for method in methods.values():
                if (
                    method.owner != voice_class.descriptor
                    or not shape(method, "Z", (), False)
                    or revoke_state not in method.calls
                    or not VOICE_NUMBERS.issubset(method.numbers)
                    or not any(field_type == "I" for _, field_type in method.fields)
                    or not any(
                        reference_shape(
                            call,
                            NAME_CARD_API,
                            "isNameCardLinkMessage",
                            "Z",
                            (None,),
                        )
                        for call in method.calls
                    )
                    or not any(
                        reference_shape(
                            call,
                            NAME_CARD_API,
                            "isNameCardStackLinkMessage",
                            "Z",
                            (None,),
                        )
                        for call in method.calls
                    )
                ):
                    continue
                results.append(
                    {
                        "forward_check": method.descriptor,
                        "revoke_state_dependency": revoke_state,
                    }
                )
    return unique_candidates(results)


def unique_candidates(candidates: Iterable[dict[str, str]]) -> list[dict[str, str]]:
    unique: dict[str, dict[str, str]] = {}
    for candidate in candidates:
        key = json.dumps(candidate, sort_keys=True, separators=(",", ":"))
        unique[key] = candidate
    return list(unique.values())


def feature_result(feature: str, candidates: list[dict[str, str]]) -> dict:
    return {
        "feature": feature,
        "status": (
            "unique"
            if len(candidates) == 1
            else ("not_found" if not candidates else "ambiguous")
        ),
        "candidate_count": len(candidates),
        "candidates": candidates,
    }


def validate_apk(path: Path) -> dict:
    apk = APK(str(path))
    first_methods, first_classes = scan_first_pass(apk)
    targets = target_class_names(first_methods.values())
    target_methods, target_classes, dex_count = scan_target_classes(apk, targets)
    methods = {**first_methods, **target_methods}
    classes = {**first_classes, **target_classes}

    receipts = receipt_chains(methods, classes)
    anti = anti_chains(receipts, methods, classes)
    features = [
        feature_result("photo_replacement", photo_candidates(methods, classes)),
        feature_result("read_receipt_guard", receipts),
        feature_result("anti_revoke", anti),
        feature_result("voice_forward", voice_candidates(anti, methods, classes)),
    ]
    package_name = apk.get_package()
    return {
        "file": path.name,
        "sha256": sha256(path),
        "package": package_name,
        "package_matches": package_name == TARGET_PACKAGE,
        "version_name": apk.get_androidversion_name(),
        "version_code": apk.get_androidversion_code(),
        "dex_count": dex_count,
        "features": features,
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
        "schema": 2,
        "target_package": TARGET_PACKAGE,
        "contract_count": 4,
        "evidence_dimensions": [
            "semantic_strings",
            "parameters_and_return",
            "numeric_constants",
            "call_chain",
            "field_structure",
            "class_hierarchy",
        ],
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
