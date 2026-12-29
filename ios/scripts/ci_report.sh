#!/bin/bash
# Shows what matters of an xcodebuild log on the run's page: errors, failed tests, results.
title=$1 log=$2
text=$(grep -E "error:|fatal|\*\* .* \*\*|Executed [0-9]+ tests|^LIVE |Test Case .*(failed|passed)|Restarting after" "$log" | sed "s|$GITHUB_WORKSPACE/||g" | awk '!seen[$0]++' | cut -c1-600 | head -c 30000)
[ -n "$text" ] || text=$(tail -c 3000 "$log")
printf '### %s\n```\n%s\n```\n' "$title" "$text" >> "$GITHUB_STEP_SUMMARY"
text=${text//'%'/%25}; text=${text//$'\r'/}; text=${text//$'\n'/%0A}
echo "::notice title=$title::$text"
