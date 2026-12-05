#!/bin/sh
# Verifies that a valid dSYM bundle exists before the Crashlytics upload script runs.
# Called by the Xcode "Run Script" build phase for Release/Archive builds.
# Always exits 0 so a missing dSYM produces a warning rather than a build failure.

DSYM_PATH="${DWARF_DSYM_FOLDER_PATH}/${DWARF_DSYM_FILE_NAME}"
DWARF_PATH="${DSYM_PATH}/Contents/Resources/DWARF/${TARGET_NAME}"

if [ -z "${DWARF_DSYM_FOLDER_PATH}" ] || [ -z "${DWARF_DSYM_FILE_NAME}" ]; then
    echo "warning: Crashlytics symbol check — DWARF_DSYM_FOLDER_PATH or DWARF_DSYM_FILE_NAME is not set. Skipping verification."
    exit 0
fi

if [ ! -d "${DSYM_PATH}" ]; then
    echo "warning: Crashlytics symbol check — dSYM bundle not found at ${DSYM_PATH}. Ensure DEBUG_INFORMATION_FORMAT = dwarf-with-dsym in Release."
    exit 0
fi

if [ ! -f "${DWARF_PATH}" ]; then
    echo "warning: Crashlytics symbol check — DWARF binary not found at ${DWARF_PATH}. Symbolicated stack traces may be unavailable."
    exit 0
fi

echo "note: Crashlytics symbol check passed — ${DWARF_PATH}"
exit 0
