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