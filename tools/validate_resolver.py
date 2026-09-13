#!/usr/bin/env python3
"""Validate sidekick-tool semantic resolver contracts against local APK files.

The validator mirrors the production resolver without storing version-specific
or obfuscated names. It uses semantic strings, signatures, call chains, fields
and class hierarchy. APKs and reports stay outside git.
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
TOP_BAR_VIEW = "Lcom/tencent/wework/common/views/TopBarView;"
MAIN_ACTIVITY = "Lcom/tencent/wework/launch/WwMainActivity;"
ENTERPRISE_API = "Lcom/tencent/wework/enterprisemgr/EnterpriseMgrApiImpl;"
ATTENDANCE_SERVICE = "Lcom/tencent/wework/foundation/logic/AttendanceService;"
ATTENDANCE_PACKAGE_PREFIX = "Lcom/tencent/wework/enterprise/attendance/"
CUSTOM_CAMERA_X_ACTIVITY = (
    "Lcom/tencent/wework/msg/controller/camerax/CustomCameraXActivity;"
)
MESSAGE_API_IMPL = "Lcom/tencent/wework/msg/temp/MsgApiImpl;"
FOUNDATION_APPLICATION = "Lcom/tencent/wework/foundation/logic/Application;"
WEWORK_SERVICE = "Lcom/tencent/wework/foundation/impl/WeworkServiceImpl;"
TENCENT_LOCATION_MANAGER = (
    "Lcom/tencent/map/geolocation/sapp/TencentLocationManager;"
)
TENCENT_LOCATION = "Lcom/tencent/map/geolocation/sapp/TencentLocation;"
TENCENT_LOCATION_LISTENER = (
    "Lcom/tencent/map/geolocation/sapp/TencentLocationListener;"
)
BASE_TARGET_CLASSES = {
    MESSAGE_ITEM_VIEW,
    CONVERSATION_SERVICE,
    TOP_BAR_VIEW,
    MAIN_ACTIVITY,
    ENTERPRISE_API,
    ATTENDANCE_SERVICE,
    CUSTOM_CAMERA_X_ACTIVITY,
    MESSAGE_API_IMPL,
    FOUNDATION_APPLICATION,
    WEWORK_SERVICE,
    TENCENT_LOCATION_MANAGER,
}

SEMANTIC_GROUPS = {
    "photo": {"CameraPostWaterMarkHelper", "6909e854:unknown"},
    "photo_upload": {"doUploadFace,vid:", ",forceAdd:"},
    "photo_capture": {"Photo captured: ", "Photo displayed: "},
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
            is_target = owner in BASE_TARGET_CLASSES
            if is_target:
                classes[owner] = class_record(class_def)
            if not dex_has_anchor and not is_target:
                for method in class_def.get_methods():
                    parameters, returns = split_prototype(method.get_descriptor())
                    if (
                        returns == BITMAP
                        and len(parameters) == 2
                        and parameters[0] == BITMAP
                        and "static" in method.get_access_flags_string().split()
                    ):
                        record = method_record(owner, method)
                        methods[record.descriptor] = record
                continue
            for method in class_def.get_methods():
                parameters, returns = split_prototype(method.get_descriptor())
                if is_target:
                    record = method_record(owner, method)
                    methods[record.descriptor] = record
                if not dex_has_anchor:
                    continue
                strings = method_strings(method)
                if all_anchors.intersection(strings):
                    record = method_record(owner, method, strings)
                    methods[record.descriptor] = record
    return methods, classes


def target_class_names(first_methods: Iterable[MethodRecord]) -> set[str]:
    methods = tuple(first_methods)
    targets = set(BASE_TARGET_CLASSES)
    for method in methods:
        if shape(method, BITMAP, (BITMAP, None), True):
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
        if method.owner == ENTERPRISE_API:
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


def exact_methods(
    methods: dict[str, MethodRecord],
    owner: str,
    name: str,
    returns: str,
    parameters: tuple[str | None, ...],
    is_static: bool | None,
) -> list[MethodRecord]:
    return [
        method
        for method in methods.values()
        if method.owner == owner
        and method.name == name
        and shape(method, returns, parameters, is_static)
    ]


def platform_candidates(feature: str) -> list[dict[str, str]]:
    if feature == "system_location":
        return [
            {
                "last_known": "Landroid/location/LocationManager;->getLastKnownLocation(Ljava/lang/String;)Landroid/location/Location;",
                "latitude": "Landroid/location/Location;->getLatitude()D",
                "longitude": "Landroid/location/Location;->getLongitude()D",
            }
        ]
    return [
        {
            "connection_info": "Landroid/net/wifi/WifiManager;->getConnectionInfo()Landroid/net/wifi/WifiInfo;",
            "ssid": "Landroid/net/wifi/WifiInfo;->getSSID()Ljava/lang/String;",
            "bssid": "Landroid/net/wifi/WifiInfo;->getBSSID()Ljava/lang/String;",
            "mac": "Landroid/net/wifi/WifiInfo;->getMacAddress()Ljava/lang/String;",
        }
    ]


def tencent_location_candidates(methods: dict[str, MethodRecord]) -> list[dict[str, str]]:
    manager = [
        method for method in methods.values() if method.owner == TENCENT_LOCATION_MANAGER
    ]
    requests = sorted(
        (
            method
            for method in manager
            if method.name in {"requestLocationUpdates", "requestSingleFreshLocation"}
            and method.returns == "I"
            and TENCENT_LOCATION_LISTENER in method.parameters
        ),
        key=lambda method: method.descriptor,
    )
    remove = [
        method
        for method in manager
        if method.name == "removeUpdates"
        and shape(method, "V", (TENCENT_LOCATION_LISTENER,), False)
    ]
    last_known = [
        method
        for method in manager
        if method.name == "getLastKnownLocation"
        and shape(method, TENCENT_LOCATION, (), False)
    ]
    if len(requests) != 4 or len(remove) != 1 or len(last_known) != 1:
        return []
    candidate = {
        f"request_{index}": method.descriptor
        for index, method in enumerate(requests)
    }
    candidate["remove_updates"] = remove[0].descriptor
    candidate["last_known"] = last_known[0].descriptor
    return [candidate]


def quick_menu_candidates(methods: dict[str, MethodRecord]) -> list[dict[str, str]]:
    setters = sorted(
        (
            method
            for method in methods.values()
            if method.owner == TOP_BAR_VIEW
            and method.name == "setButton"
            and method.returns == "V"
            and not method.is_static
            and 3 <= len(method.parameters) <= 5
            and method.parameters[0] == "I"
        ),
        key=lambda method: method.descriptor,
    )
    finish = exact_methods(methods, TOP_BAR_VIEW, "onFinishInflate", "V", (), False)
    activity_result = exact_methods(
        methods,
        MAIN_ACTIVITY,
        "onActivityResult",
        "V",
        ("I", "I", "Landroid/content/Intent;"),
        False,
    )
    lookups: set[str] = set()
    for setter in setters:
        for call in setter.calls:
            if reference_shape(call, TOP_BAR_VIEW, None, "Landroid/widget/TextView;", ("I",)):
                lookups.add(normalize(call))
    if len(setters) != 7 or len(finish) != 1 or len(activity_result) != 1 or len(lookups) != 1:
        return []
    candidate = {
        "finish_inflate": finish[0].descriptor,
        **{f"set_button_{index}": value.descriptor for index, value in enumerate(setters)},
        "activity_result": activity_result[0].descriptor,
        "button_lookup": next(iter(lookups)),
    }
    return [candidate]


def watermark_candidates(methods: dict[str, MethodRecord]) -> list[dict[str, str]]:
    matches = exact_methods(
        methods,
        ENTERPRISE_API,
        "isChatWatermarkEnabled",
        "Z",
        (),
        False,
    )
    return [{"watermark_enabled": matches[0].descriptor}] if len(matches) == 1 else []


def tablet_candidates(methods: dict[str, MethodRecord]) -> list[dict[str, str]]:
    application = exact_methods(
        methods, FOUNDATION_APPLICATION, "isAndroidPad", "Z", (), True
    )
    service = exact_methods(methods, WEWORK_SERVICE, "isAndroidPad", "Z", (), False)
    if len(application) != 1 or len(service) != 1:
        return []
    return [
        {
            "application": application[0].descriptor,
            "service": service[0].descriptor,
        }
    ]


def receipt_chains(
    methods: dict[str, MethodRecord], classes: dict[str, ClassRecord]
) -> list[dict[str, str]]:
    primary_candidates: list[tuple[MethodRecord, str]] = []
    for method in methods.values():
        if (
            not shape(method, "Z", (MESSAGE,), False)
            or not SEMANTIC_GROUPS["receipt_primary"].issubset(method.strings)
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
        if (
            not shape(orchestrator, "Z", (MESSAGE,), False)
            or not SEMANTIC_GROUPS["receipt_orchestrator"].issubset(
                orchestrator.strings
            )
        ):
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


def expanded_receipt_candidates(
    methods: dict[str, MethodRecord], classes: dict[str, ClassRecord]
) -> list[dict[str, str]]:
    capabilities: list[tuple[MethodRecord, str]] = []
    for api in exact_methods(
        methods,
        ENTERPRISE_API,
        "isNewPersonalMessageStateEnabled",
        "Z",
        (),
        False,
    ):
        calls = {
            call
            for call in api.calls
            if reference_shape(call, None, None, "Z", ())
            and not split_method_reference(call)[0].startswith(
                ("Ljava/", "Landroid/")
            )
        }
        for call in calls:
            target = call_record(call, methods)
            if target is not None and target.is_static:
                capabilities.append((api, call))

    auto = exact_methods(
        methods,
        CONVERSATION_SERVICE,
        "SetAutoSendAckPosition",
        "V",
        (MESSAGE,),
        False,
    )
    front = exact_methods(
        methods,
        CONVERSATION_SERVICE,
        "SetFrontAckPosition",
        "V",
        (MESSAGE,),
        False,
    )
    if len(capabilities) != 1 or len(auto) != 1 or len(front) != 1:
        return []
    api, model = capabilities[0]
    results = []
    for candidate in receipt_chains(methods, classes):
        results.append(
            {
                "primary": candidate["primary"],
                "orchestrator": candidate["orchestrator"],
                "api_capability": api.descriptor,
                "model_capability": model,
                "ack_dispatch": candidate["ack_dispatch"],
                "ack_auto_position": auto[0].descriptor,
                "ack_front_position": front[0].descriptor,
            }
        )
    return unique_candidates(results)


def message_binders(methods: dict[str, MethodRecord]) -> list[dict[str, str]]:
    view_methods = [
        method for method in methods.values() if method.owner == MESSAGE_ITEM_VIEW
    ]
    results: dict[str, dict[str, str]] = {}
    for getter in view_methods:
        if getter.name != "getMessageItem" or getter.parameters or getter.returns == "V":
            continue
        model = getter.returns
        for candidate in view_methods:
            if not shape(candidate, "V", (None, model), False):
                continue
            model_calls = 0
            for call in candidate.calls:
                try:
                    call_owner, _, _, _ = split_method_reference(call)
                except ValueError:
                    continue
                model_calls += call_owner == model
            if model_calls >= 2:
                results[candidate.descriptor] = {
                    "badge_model_getter": getter.descriptor,
                    "badge_binder": candidate.descriptor,
                }
    return [results[key] for key in sorted(results)]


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
                    model_flag_getters = sorted(
                        {
                            normalize(call)
                            for call in instance.calls
                            if reference_shape(call, None, None, "I", ())
                        }
                    )
                    if (
                        pb_calls >= 2
                        and int_predicate
                        and len(model_flag_getters) == 1
                    ):
                        results.append(
                            {
                                "message_predicate": message_predicate.descriptor,
                                "protobuf_predicate": protobuf.descriptor,
                                "instance_predicate": instance.descriptor,
                                "model_flag_getter": model_flag_getters[0],
                            }
                        )
    binders = message_binders(methods)
    if len(binders) != 1:
        return []
    return unique_candidates(
        {**candidate, **binders[0]}
        for candidate in results
    )


def photo_candidates(
    methods: dict[str, MethodRecord], classes: dict[str, ClassRecord]
) -> list[dict[str, str]]:
    candidate: dict[str, str] = {}

    capture_boundaries = [
        method
        for method in methods.values()
        if SEMANTIC_GROUPS["photo_capture"].issubset(method.strings)
        and method.owner == CUSTOM_CAMERA_X_ACTIVITY
        and shape(
            method,
            "V",
            (BITMAP, "Ljava/lang/String;", "I"),
            False,
        )
        and any(
            reference_shape(
                call,
                "Landroid/widget/ImageView;",
                "setImageBitmap",
                "V",
                (BITMAP,),
            )
            for call in method.calls
        )
    ]
    if len(capture_boundaries) == 1:
        candidate["camera_capture"] = capture_boundaries[0].descriptor

    result_boundaries = exact_methods(
        methods,
        MESSAGE_API_IMPL,
        "parsePhotoUrlFromIntent_CustomCameraActivity",
        "Ljava/lang/String;",
        ("Landroid/content/Intent;",),
        False,
    )
    if len(result_boundaries) == 1:
        candidate["camera_result"] = result_boundaries[0].descriptor

    upload_boundaries = [
        method
        for method in methods.values()
        if SEMANTIC_GROUPS["photo_upload"].issubset(method.strings)
        and method.owner.startswith(ATTENDANCE_PACKAGE_PREFIX)
        and shape(method, "V", ("Ljava/lang/String;", "Z"), False)
        and any(
            reference_shape(
                call,
                ATTENDANCE_SERVICE,
                "getService",
                ATTENDANCE_SERVICE,
                (),
            )
            for call in method.calls
        )
    ]
    if len(upload_boundaries) == 1:
        candidate["upload_path"] = upload_boundaries[0].descriptor

    pipelines: list[MethodRecord] = []
    for method in methods.values():
        if not shape(method, BITMAP, (BITMAP, None), True):
            continue
        parameter = classes.get(method.parameters[1])
        if (
            parameter is not None
            and parameter.field_types.count(BITMAP) >= 1
            and parameter.field_types.count("Ljava/lang/String;") >= 1
            and parameter.field_types.count("I") >= 3
        ):
            pipelines.append(method)
    if len(pipelines) == 1:
        candidate["pipeline"] = pipelines[0].descriptor

    if candidate:
        candidate.update(
            {
                "platform_camera_start_2": (
                    "Landroid/app/Activity;->startActivityForResult"
                    "(Landroid/content/Intent;I)V"
                ),
                "platform_camera_start_3": (
                    "Landroid/app/Activity;->startActivityForResult"
                    "(Landroid/content/Intent;ILandroid/os/Bundle;)V"
                ),
                "platform_activity_result": (
                    "Landroid/app/Activity;->onActivityResult"
                    "(IILandroid/content/Intent;)V"
                ),
                "platform_activity_resume": "Landroid/app/Activity;->onResume()V",
            }
        )
    return [candidate] if candidate else []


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
            binder = any(
                shape(method, "V", (None, getter.returns), False)
                and sum(
                    split_method_reference(call)[0] == getter.returns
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
                    method.owner != getter.returns
                    or not shape(method, "Z", (), False)
                    or "final" not in method.access.split()
                    or revoke_state not in method.calls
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
                        "message_item_getter": getter.descriptor,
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

    receipts = expanded_receipt_candidates(methods, classes)
    anti = anti_chains(receipts, methods, classes)
    features = [
        feature_result("system_location", platform_candidates("system_location")),
        feature_result("tencent_location", tencent_location_candidates(methods)),
        feature_result("wifi_identity", platform_candidates("wifi_identity")),
        feature_result("quick_menu", quick_menu_candidates(methods)),
        feature_result("chat_watermark", watermark_candidates(methods)),
        feature_result("photo_replacement", photo_candidates(methods, classes)),
        feature_result("read_receipt_guard", receipts),
        feature_result("anti_revoke", anti),
        feature_result("tablet_mode", tablet_candidates(methods)),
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
        "schema": 3,
        "target_package": TARGET_PACKAGE,
        "contract_count": 10,
        "evidence_dimensions": [
            "stable_platform_api",
            "stable_target_boundary",
            "semantic_strings",
            "parameters_and_return",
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
