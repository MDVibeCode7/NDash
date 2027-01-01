# NDash 0.4.12 · field notes

## Returning from Home

Returning to the same open dashboard starts a new listener session immediately. Until the radio responds, Street, Track and My Dash can show the previous oil and coolant readings as **LAST**. Each reading expires 30 seconds after its original receipt. A valid reading clears its own label even if the number is unchanged. Another Home trip does not reset the clock. Manual reconnect, exiting the app or a newly created dashboard starts without this fallback.

The fallback is in memory only. It does not count as a reading for recordings, graphs, peaks, reminders, signal health or automatic recovery. Leaving the dashboard for Home still ends an active report; returning does not start a new one.

## Automatic factory-feed recovery

If opening or returning to the app leaves **both temperature feeds silent**, or if packets stop during a session, NDash can renew the shared N Mode listener on its worker. With recent positive RPM or a fresh moving speed sample it first checks at 10 seconds of silence, then backs off 20 and 40 seconds. One probe only for a moving session with no previous RPM or temperature evidence. A transient startup registration failure also gets bounded retries; missing APIs and denied access do not. The cap is three consecutive attempts and five total per connection session. A valid temperature resets the consecutive budget. Backgrounding cancels pending work. **Reconnect factory feed** is still available and starts a new session.

An automatic renewal doesn't restart the drive log or reset the dashboard. The shared subscription may briefly pause callbacks; no timestamp is extended. An invalid temperature packet is not silence: oil and coolant are evaluated separately. A valid reading becomes **LAST** on an invalid update or after 10 seconds of silence, then disappears at 30 seconds from its last valid receipt. LAST is never recorded as fresh. No recovery can guarantee the head unit will publish a signal.

**Drive paddles:** After an automatic `TEMP_GAP` renewal, only still-fresh Drive context can qualify a **new** compatible packet. NDash never restores the old number or extends its 500 ms lifetime. A manual reconnect starts clean. If the session starts mid-override, a new confirmed **D** must precede a numbered Drive target.

If temperatures drop out, once parked check **Settings → Diagnostics → Signal check** before manually reconnecting. Note whether RPM, speed and one or both temperatures were present, and the retry status. Only if needed, use an optional private Advanced report. A new report captures future events, not past ones. `listener_at_start`, `auto_retries`, `manual_reconnects`, `temp_returns`, `listener_events_ms` and `listener_events_omitted` separate attempted connections from actual valid temperature returns. FIRST_TEMP means no initial packet, TEMP_GAP means a prior packet went quiet, SILENT means motion without recent positive RPM, and CONNECT means retry after a failed subscription. REGISTERED is not data. TEMP_RETURN means at least one channel became valid after an attempt, not proof that the retry caused it.

The V10 report includes counts of equal or changing temperature pairs and notes when a quiet thermal feed overlaps fresh RPM and gear. Neither proves the factory cadence or why a later reading returned. See [the volunteer guide](FIELD-LOG-GUIDE.md).

From build 40, `listener_session_attempts_at_snapshot` is the number of automatic attempts already used in the current listener session when the capture takes its initial snapshot (0–5, blank if unavailable). `auto_retries` counts automatic attempts recorded during this capture. The snapshot is not a lifetime counter; do not add the fields to infer a total across reconnects. V7 reports from before build 40 lack the snapshot. Faster dashboard reads do not request more registrations.