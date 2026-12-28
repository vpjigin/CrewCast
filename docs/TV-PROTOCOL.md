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

## Pairing

Plain HTTP to the address the announcement came from, on `httpPort`. Every request from a TV has the header
`X-Crewcast-TV: 1`. These work before pairing, but only while sharing is on and only from a private network
address, never through the public link:

| Request | Answer |
|---------|--------|
| `GET /api/tv/info` | `instanceId` and `name`, for a TV where the address was typed in |
| `POST /api/tv/pair` with `{"tvId":"…","name":"Living room"}` | `requestId`, a 4‑digit `code` and `expiresInSeconds` |
| `GET /api/tv/pair/<requestId>` | `status`: `pending`, `allowed`, `denied` or `expired`. `allowed` comes once, with the `token` |
| `DELETE /api/tv/pair/<requestId>` | Takes the question back |

1. The TV asks, and shows the code.
2. The computer shows the same code, and its owner clicks Allow. On a headless server they type `allow 1234`.
3. The TV asks for the answer every second, and keeps the token it gets.
4. From then on it sends `Authorization: Bearer <token>` with every request, the video itself included.

- `tvId` is a random ID the TV makes for itself. Pairing again with the same one replaces the old token.
- The computer keeps only a SHA‑256 hash of the token, in `~/.crewcast/paired-tvs.json`.
- A token works only from a private network address. It survives restarts and **New link**, and ends when the owner
  removes the TV in Settings.
- `429` means three questions are already open, or this address was refused three times. Stopping sharing resets both.
- The network traffic isn't encrypted, so someone who can record traffic on the same Wi‑Fi could copy a token. That
  is also true for the normal Wi‑Fi link.

## Getting videos

| Request | Answer |
|---------|--------|
| `GET /api/browse` | Everything shared: `title`, `folders[]` (`id`, `name`) and `files[]` (`id`, `name`, `kindKey`, `ext`, `sizeBytes`) |
| `GET /api/browse?folder=<id>` | The same for one folder |
| `GET /file/<id>` | The original file, with `Range` support for seeking |

The TV shows only files whose `kindKey` is `VIDEO`. It doesn't use `/stream/<id>`, which may convert the file.

| Status | Meaning |
|--------|---------|
| 403 | The TV isn't paired, or was removed |
| 404 | The file or folder isn't shared any more |
| 503 | Sharing is off |

## Not built yet

- Thumbnails and video lengths
- Asking the computer for a compatible version when the TV can't play the original
