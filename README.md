# Instant Messenger Framework

A Java TCP instant messenger project with a console client and Swing GUI.

## Requirements
- Java 17 or newer

## Compile
```bash
javac -d out src/messenger/*.java
```

## Run the server
```bash
java -cp out messenger.MessengerServer
```

## Run the Swing client
```bash
java -cp out messenger.MessengerGUI
```

Run a second client to test messaging between users.

### Demo accounts
- `alice` / `alice123`
- `bob` / `bob123`
- `charlie` / `charlie123`

This is a class-project starter. File transfer is not implemented yet, and the demo authentication is not intended for production use.

## File transfer (feature branch)

The Swing client supports sending files to an online user. Select the recipient in the Online users list, click **Send File**, and choose a file. Transfers are sent in base64-encoded chunks over the existing TCP connection; the receiver saves completed files under `received-files/`. The current limit is 50 MB per file. Both users must be online, and the sender should keep the client open until the transfer finishes.

File transfer is implemented in `feat/File_Transfer`; it is not yet merged into `main`.
