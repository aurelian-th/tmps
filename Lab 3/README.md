# ManaCar — Behavioral Design Patterns (Lab 3)

Pure Java 21 fleet telemetry application extending ManaCar with three interacting behavioral design patterns: **Strategy**, **Observer**, and **Command**.

## Build

```bash
mkdir -p target/classes
javac -d target/classes $(find src -name "*.java")
```

## Run unit tests

```bash
java -cp target/classes client.FleetBehavioralTest
```

## Run automated demonstration

```bash
java -cp target/classes client.Main --demo
```

## Run interactive console

```bash
java -cp target/classes client.Main
```
