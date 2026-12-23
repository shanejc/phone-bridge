#!/bin/bash
# Phone Bridge MCP Server launcher
# Set PHONE_BRIDGE_URL to your phone's IP before running

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/venv/bin/activate"

# Read phone IP from config if not set
if [ -z "$PHONE_BRIDGE_URL" ]; then
    if [ -f "$SCRIPT_DIR/.phone-bridge-url" ]; then
        PHONE_BRIDGE_URL=$(cat "$SCRIPT_DIR/.phone-bridge-url")
        export PHONE_BRIDGE_URL
    fi
fi

if [ -z "$PHONE_BRIDGE_URL" ]; then
    echo "ERROR: PHONE_BRIDGE_URL is not set."
    echo "Either export it: export PHONE_BRIDGE_URL=http://192.168.1.xxx:8745"
    echo "Or write it to: $SCRIPT_DIR/.phone-bridge-url"
    exit 1
fi

echo "Phone Bridge MCP Server starting..."
echo "Connecting to: $PHONE_BRIDGE_URL"

exec python "$SCRIPT_DIR/mcp/src/server.py"
