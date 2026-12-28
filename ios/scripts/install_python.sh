#!/bin/bash
# Xcode build step: puts Python's library into the app, its compiled modules as the frameworks iOS
# wants. The work is done by the script that comes with Python for iOS.
set -e
# An unsigned build (made to be signed at install time) still needs something to sign these with.
export EXPANDED_CODE_SIGN_IDENTITY="${EXPANDED_CODE_SIGN_IDENTITY:--}"
source "$PROJECT_DIR/vendor/Python.xcframework/build/utils.sh"
install_python vendor/Python.xcframework
