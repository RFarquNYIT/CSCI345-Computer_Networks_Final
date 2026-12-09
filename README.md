# Instant Messenger Framework

A Java TCP instant messenger project with a console client and Swing GUI.

## Requirements
- Java 17 or newer

## Compile
```bash
javac -d out src/messenger/*.java
```

## Run the server
Start this on the computer acting as the server:
```bash
java -cp out messenger.MessengerServer
```

## Run the Swing client
On the server computer:
```bash
java -cp out messenger.MessengerGUI
```

On another computer on the same network, replace the host with the server computer's LAN IP:
```bash
java -cp out messenger.MessengerGUI 192.168.1.25
```
Allow inbound TCP port 6789 through the server computer's firewall. The sample address above is only an example.

## Demo accounts
- `alpha` / `alpha123`
- `beta` / `beta123`
- `charlie` / `charlie123`
- `daniel` / `daniel123`
- `Eren Yeager` / `Eren123`
- `frank` / `frank123`

## Features
- Direct messages between online users
- Live presence statuses shown beside online usernames; use `/status Available`, `/status Away`, or another short status
- Account creation from the sign-in dialog
- Group creation with existing usernames and group messaging
- File transfer to an online user, up to 50 MB per file; received files are saved under `received-files/`

### Group chats
Click **Create Group**, enter a group name (letters, numbers, underscores, or hyphens), and enter other usernames separated by commas. Select the group in the list and send a message, or use:
```
/gmsg group-name your message
```

### Account storage and security
Demo accounts and accounts created from the GUI are stored in server memory. Newly registered accounts and groups are lost when the server restarts. Passwords are currently stored as plain text in this class-project implementation; do not reuse real passwords or expose this server to the public internet. A production version should use persistent storage, salted password hashing, TLS, and proper authorization.

## Network notes
For initial cross-device testing, connect both computers to the same Wi-Fi/LAN, run the server on one computer, and connect clients using its LAN IP. For connections across separate networks, use a properly secured VPN or carefully configured hosting. Do not expose the current unauthenticated/encrypted prototype directly to the public internet.

## Branch
These changes are on `feat/File_Transfer`; they have not been merged into `main`.
