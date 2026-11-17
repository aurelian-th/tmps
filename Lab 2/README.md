# ManaCar — Structural Design Patterns (Lab 2)

Pure Java 21 fleet telemetry application extending Lab 1 with three interacting structural design patterns: **Decorator**, **Proxy**, and **Facade**.

## Build

```bash
mkdir -p target/classes
javac -d target/classes $(find src -name "*.java")
```

## Run unit tests

```bash
java -cp target/classes client.FleetStructuralTest
```

## Run automated demonstration

```bash
java -cp target/classes client.Main --demo
```

## Run interactive console

```bash
java -cp target/classes client.Main
```

