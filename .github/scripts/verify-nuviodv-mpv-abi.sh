#!/usr/bin/env bash
# Verify that an APK carries the patched libmpv for one ABI: exactly one libmpv entry for
# that ABI, the expected ELF class/machine, and the libdovi RPU parser export.
# Usage: verify-nuviodv-mpv-abi.sh <apk> <arm64-v8a|armeabi-v7a> [scratch-dir]
set -euo pipefail

apk="$1"
abi="$2"
scratch="${3:-${RUNNER_TEMP:-/tmp}}"

case "${abi}" in
  arm64-v8a)   expected_class='ELF64'; expected_machine='AArch64' ;;
  armeabi-v7a) expected_class='ELF32'; expected_machine='ARM' ;;
  *) echo "Unsupported ABI: ${abi}" >&2; exit 2 ;;
esac

mapfile -t mpv_entries < <(unzip -Z1 "${apk}" | grep -E "^lib/${abi}/libmpv\.so$" || true)
[[ "${#mpv_entries[@]}" -eq 1 ]] || { echo "${apk}: expected one lib/${abi}/libmpv.so" >&2; exit 1; }

lib="${scratch}/libmpv-${abi}.so"
unzip -p "${apk}" "lib/${abi}/libmpv.so" > "${lib}"
readelf -h "${lib}" > "${lib}.header.txt"
readelf -Ws "${lib}" > "${lib}.symbols.txt"
grep -Eq "Class:[[:space:]]+${expected_class}$" "${lib}.header.txt"
grep -Eq "Machine:[[:space:]]+${expected_machine}$" "${lib}.header.txt"
grep -q 'dovi_parse_rpu' "${lib}.symbols.txt"
echo "${apk}: lib/${abi}/libmpv.so ${expected_class} ${expected_machine} with dovi_parse_rpu"
