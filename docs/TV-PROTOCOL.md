# TV protocol

How the Android TV app finds a computer that is sharing, and gets videos from it. If you change anything here,
change `server/.../discovery` and `android-tv/.../discovery` together.

## Finding computers

UDP port **47821**, UTF‑8 JSON, at most 1024 bytes per message. Every message has `"v": 1` and
`"app": "crewcast"`. Anything else is ignored.

| Message | Sent by | When |
|---------|---------|------|
| `announce` | Computer | Broadcast every 2 seconds while sharing, and as a direct reply to a `probe` |
| `probe` | TV | Broadcast when the Find screen opens, then every 3 seconds |
| `bye` | Computer | Broadcast when sharing stops or Crewcast quits |

```json
{"v":1,"app":"crewcast","type":"announce","instanceId":"9f1c…","name":"Jigins-MacBook","httpPort":54321,"videoCount":12}
{"v":1,"app":"crewcast","type":"probe"}
{"v":1,"app":"crewcast","type":"bye","instanceId":"9f1c…"}
```

- `instanceId` is a random ID that stays the same for one computer. The HTTP port changes every time Crewcast
  starts, so recognise a computer by this ID and not by its address.
- The computer answers one probe per second from each address, and only private network addresses.
- The TV takes the address from the packet itself. It forgets a computer after 7 seconds of silence, and accepts
  `bye` only from the address it knows for that computer.
- Messages are visible to every device on the network. They must never contain the access key, a link, or the
  names of files or folders.

## Getting videos

Plain HTTP to the address the announcement came from, on `httpPort`.

| Request | Answer |
|---------|--------|
| `GET /api/browse` | Everything shared: `title`, `folders[]` (`id`, `name`) and `files[]` (`id`, `name`, `kindKey`, `ext`, `sizeBytes`) |
| `GET /api/browse?folder=<id>` | The same for one folder |
| `GET /file/<id>` | The original file, with `Range` support for seeking |

The TV shows only files whose `kindKey` is `VIDEO`. It doesn't use `/stream/<id>`, which may convert the file.

| Status | Meaning |
|--------|---------|
| 403 | The TV isn't allowed in. For now this needs **Allow same‑Wi‑Fi access** on the computer |
| 404 | The file or folder isn't shared any more |
| 503 | Sharing is off |

## Not built yet

- Pairing, so a TV can be allowed in without opening access to the whole network
- Thumbnails and video lengths
- Asking the computer for a compatible version when the TV can't play the original
