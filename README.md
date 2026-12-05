# ScorpionChess

A Java 17 Swing chess application. Local play and AI use the object-based engine; the experimental bitboard engine is not connected to gameplay.

## Build and verify

Install a JDK version 17 or newer and set `JAVA_HOME` to its installation directory. The wrapper downloads checksum-pinned Maven 3.9.16 on its first run, so a separate Maven installation is unnecessary. Internet access is required initially for Maven and dependencies; subsequent cached builds can use `--offline`.

Windows PowerShell:

```powershell
.\mvnw.cmd --batch-mode "-DargLine=-Djava.awt.headless=true" clean verify
```

Linux/macOS:

```sh
sh ./mvnw --batch-mode -DargLine=-Djava.awt.headless=true clean verify
```

`verify` runs the chess/session/controller/file regressions, builds the executable JAR, then launches that JAR in a separate JVM from a temporary working directory. The packaged check verifies the entry point, Java 17 class format, engine initialization, and all 13 bundled images. It does not open or test the Swing window.

The build enforces JDK 17+ and Maven 3.9 or newer in the 3.x series, compiles against Java 17 APIs using `--release 17`, and uses UTF-8. Build plugins are pinned; archive timestamps use the checked-in `project.build.outputTimestamp`. Change that timestamp deliberately when preparing a release. Application dependency upgrades remain separate from this build configuration.

GitHub Actions is configured to run clean verification on Windows and Linux with Java 17, plus Linux with Java 21. Reports are uploaded even when verification fails. A local successful build does not establish that these hosted jobs have run.

## Run

Use Java 17 or newer in a graphical desktop session:

```sh
java -jar target/ScorpionChess-1.0-SNAPSHOT.jar
```

The JAR includes its runtime dependencies and artwork; it can run outside the repository. For a headless packaging diagnostic:

```sh
java -Djava.awt.headless=true -jar target/ScorpionChess-1.0-SNAPSHOT.jar --smoke-test
```

The diagnostic exits with an error if engine initialization or an image fails. Normal startup schedules the Swing UI on the event dispatch thread.

## Saved games

The File menu supports loading/pasting/exporting six-field FEN and loading/saving one PGN mainline. Failed imports preserve the current game. Saves replace UTF-8 files after complete serialization; overwrite confirmation is handled by the desktop UI.

PGN preserves starting positions, legal SAN moves, tags and results. Comments, annotations and variations are skipped on import rather than retained. FEN contains a position and move counters, so repetition history before an imported FEN is unavailable.

See [regression coverage](src/test/README.md) and [implementation progress](docs/PROGRESS.md) for tested behavior and remaining limits.

## Board preferences and menus

Legal-move highlights use validated moves, including castling and en passant. Empty destinations show dots and captures show rings. Preferences provides tile/highlight colour choices, immediate highlight toggling and board flipping. Piece images are cached for board and capture-panel redraws.

Only the original piece set is bundled. Additional artwork, opening-book play and exchange analysis are disabled with explanations until implemented. Evaluate Board and Current State display in the app. Setup Game applies edits after OK; Cancel/close preserves the current configuration. Undo and Claim Draw are enabled only when available; draw claims are limited to human turns.

## Windows releases

The reproducible artifact from this build is the executable JAR above. Existing `.exe` files and the historical Launch4j log are not regenerated or validated by Maven. A maintained Launch4j configuration, runtime bundling decision, installer/signing process and Windows GUI acceptance checks remain release work; do not treat old executables as builds of the current source.
