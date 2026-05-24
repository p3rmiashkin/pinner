# Pinner

## Local Build

Build the plugin ZIP with the Gradle wrapper:

```shell
./gradlew buildPlugin
```

The installable distribution is written to `build/distributions/`, for example:

```text
build/distributions/pinner-X.Y.Z.zip
```

For a fresh package, run `./gradlew clean buildPlugin`. To test the plugin in a local IDE sandbox, run `./gradlew runIde`; the sandboxed plugin files live under `build/idea-sandbox/plugins/`.
