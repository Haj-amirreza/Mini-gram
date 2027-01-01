# Monthly archive v1

The folder root contains UTF-8 manifest.json and independent Telegram-YYYY-MM.zip files. Use the Gregorian calendar in Asia/Tehran. January through December 2026 are examples only. No hard-coded year. All numeric values below are nonnegative. Revision can also be the 64-character lowercase hexadecimal SHA-256 of the ZIP. Each month appears once. Example metadata is synthetic. Replace the size and lowercase SHA-256 with the actual ZIP byte count and digest. Omit drive_file_id if unavailable.

```json
{
  "schema_version": 1,
  "timezone": "Asia/Tehran",
  "months": [
    {
      "month": "2026-01",
      "file_name": "Telegram-2026-01.zip",
      "size_bytes": 1234,
      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
      "revision": 1,
      "channels_count": 1,
      "messages_count": 1,
      "status": "partial",
      "drive_file_id": "OPTIONAL_ID"
    }
  ]
}
```

Increase a numeric revision when changing an entry, or update the digest revision alongside sha256. Update ZIP first and manifest last. Identical hashes need no new transfer. The digest detects corruption and does not authenticate a publisher. Use complete only after verification of coverage. Use partial for known gaps and unknown if not assessed. Counts do not prove completeness. A file without a manifest has unknown coverage.

For each channel use a separate UTF-8 JSON, e.g. 42/result.json. Use a stable channel identifier across exports. Use strings for large identifiers. Keep file names unique per channel directory. Paths are relative to the JSON file. Include actual media locally in the ZIP. No external media URLs.

```json
{"channel_id":"42","name":"نمونه","category":"آموزش","messages":[
  {"id":17,"date":"2026-01-03T11:00:00+03:30","text":"نمونه","file":"files/sample.pdf"}
]}
```

An ISO 8601 offset or Z is preferred. Example 2025-12-31T20:30:00Z belongs to 2026-01. Zone-less ISO local dates are interpreted in Tehran. Telegram date_unixtime takes precedence. Monthly files must have dates in the specified month. Also accepted outside monthly bundles are a Desktop single-chat export, chats.list, left_chats.list, or JSONL with channel_id and id per line. Rich text is flattened. Use only data JSONs in a ZIP and keep manifest.json outside. Offline.html is never executed.

Merge by (channel identifier, message id). A changed month is downloaded as one ZIP. Existing messages are updated and absent messages are retained. There are no deletion tombstones. Do not move a message between months. For a full replacement explicitly remove the month first. Restrict shared format to safe integer message IDs, arrays of messages and plain relative paths. Multi-part bundles and encrypted ZIP are unsupported.

For public archive files without channel_id, chat_id, id, username or channel, a channel URL of the form https://t.me/s/Fixture_Channel is accepted as the identifier @fixture_channel. A handle rename changes that fallback identity. Prefer stable numeric IDs when available. The URL is parsed locally and never fetched.
