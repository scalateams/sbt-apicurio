# sbt-apicurio

[![CI](https://github.com/scalateams/sbt-apicurio/workflows/CI/badge.svg)](https://github.com/scalateams/sbt-apicurio/actions)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Scala Steward badge](https://img.shields.io/badge/Scala_Steward-helping-blue.svg?style=flat&logo=data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAA4AAAAQCAMAAAARSr4IAAAAVFBMVEUAAACHjojlOy5NWlrKzcYRKjGFjIbp293YycuLa3pYY2LSqql4f3pCUFTgSjNodYRmcXUsPD/NTTbjRS+2jomhgnzNc223cGvZS0HaSD0XLjbaSjElhIr+AAAAAXRSTlMAQObYZgAAAHlJREFUCNdNyosOwyAIhWHAQS1Vt7a77/3fcxxdmv0xwmckutAR1nkm4ggbyEcg/wWmlGLDAA3oL50xi6fk5ffZ3E2E3QfZDCcCN2YtbEWZt+Drc6u6rlqv7Uk0LdKqqr5rk2UCRXOk0vmQKGfc94nOJyQjouF9H/wCc9gECEYfONoAAAAASUVORK5CYII=)](https://scala-steward.org)

An SBT AutoPlugin for integrating with [Apicurio Schema Registry 3.x](https://www.apicur.io/registry/) during the build cycle. This plugin allows you to publish schemas to Apicurio Registry and pull external schemas at build time.

## Features

- **Schema Publishing**: Automatically detect and publish changed schemas to Apicurio Registry
- **Schema References**: Automatically detect and handle nested/dependent schemas across all formats
- **Dependency Ordering**: Publish schemas in correct dependency order (dependencies first)
- **Change Detection**: Hash-based comparison to only publish when schemas have changed
- **Compatibility Checking**: Validate schema compatibility before publishing
- **Schema Dependencies**: Pull schemas from registry before compilation
- **Multi-Format Support**: Avro, JSON Schema, Protobuf, OpenAPI, AsyncAPI
- **Keycloak OAuth2 Authentication**: Secure authentication with Keycloak for production environments
- **Flexible Authentication**: Optional authentication - use with or without Keycloak

## About This Project

This plugin was developed as an experiment to evaluate how effectively an LLM can generate production-quality code from simple requirements with limited direction. The codebase, tests, and documentation were initially produced using Claude (Anthropic's AI assistant).

## Installation

This plugin is published to Maven Central. Add it to your `project/plugins.sbt`:

> Requires **sbt 2.x** and **JDK 17+**. (sbt 1.x users: use the 0.3.x line, the final sbt 1.x release.)

```scala
addSbtPlugin("org.scalateams" % "sbt-apicurio" % "<version>")
```

[![Maven Central](https://img.shields.io/maven-central/v/org.scalateams/sbt-apicurio.svg?label=Maven%20Central)](https://search.maven.org/search?q=g:%22org.scalateams%22%20AND%20a:%22sbt-apicurio%22)

Check [Maven Central](https://search.maven.org/search?q=g:%22org.scalateams%22%20AND%20a:%22sbt-apicurio%22) for the latest version.

### Snapshot Releases

Snapshot versions are published on every commit to `main` branch:

```scala
resolvers += Resolver.sonatypeRepo("snapshots")
addSbtPlugin("org.scalateams" % "sbt-apicurio" % "1.0.0+<commits>-<hash>-SNAPSHOT")
```

## Quick Start

### Enable the plugin

In your `build.sbt`:

```scala
enablePlugins(ApicurioPlugin)
```

### Getting Help

Get comprehensive usage information anytime:

```bash
sbt apicurioHelp
```

This displays:
- All available tasks and settings
- Configuration examples
- Supported schema types
- Common workflows
- Your current configuration status

See [HELP_FEATURE.md](docs/HELP_FEATURE.md) for details.

### Configure required settings

```scala
// Required settings
apicurioRegistryHost := "registry.example.com"
apicurioGroupId := "com.example.myservice"

// Optional - with sensible defaults
apicurioRegistryScheme := "https"  // default: "https", can be "http" for local dev
apicurioRegistryPort := None       // default: None (uses 443 for https, 80 for http)
apicurioRegistryApiPath := "/apis/registry/v3"  // default, usually no need to change

// Option 1: Keycloak OAuth2 authentication (for production)
apicurioKeycloakConfig := Some(keycloak(
  url = "https://keycloak.example.com",
  realm = "apicurio",
  clientId = sys.env.getOrElse("KEYCLOAK_CLIENT_ID", ""),
  clientSecret = sys.env.getOrElse("KEYCLOAK_CLIENT_SECRET", "")
))

// Option 2: Unauthenticated access (for local/open registries)
apicurioKeycloakConfig := None
```

### Place your schemas

By default, the plugin looks for schemas in `src/main/schemas/`:

```
src/main/schemas/
├── UserCreated.avsc
├── OrderPlaced.avsc
└── ProductUpdated.json
```

### Publish schemas

```bash
sbt apicurioPublish
```

## Configuration

### Required Settings

| Setting | Type | Description |
|---------|------|-------------|
| `apicurioRegistryHost` | `String` | Hostname of your Apicurio Registry instance (e.g., `registry.example.com`) |
| `apicurioGroupId` | `String` | Group ID for your schemas (e.g., `com.example.myservice`) |

### Optional Settings

| Setting | Type | Default | Description |
|---------|------|---------|-------------|
| `apicurioRegistryScheme` | `String` | `https` | URL scheme: `http` or `https` |
| `apicurioRegistryPort` | `Option[Int]` | `None` | Port number (uses 443 for https, 80 for http when None) |
| `apicurioRegistryApiPath` | `String` | `/apis/registry/v3` | API path (usually no need to change) |
| `apicurioKeycloakConfig` | `Option[KeycloakConfig]` | `None` | Keycloak OAuth2 configuration for authentication |
| `apicurioCompatibilityLevel` | `CompatibilityLevel` | `BACKWARD` | Schema compatibility level |
| `apicurioSchemaPaths` | `Seq[File]` | `src/main/schemas` | Directories containing schema files |
| `apicurioPullOutputDir` | `File` | `target/schemas` | Output directory for pulled schemas |
| `apicurioPullDependencies` | `Seq[ApicurioDependency]` | `Seq.empty` | External schemas to pull |
| `apicurioPullRecursive` | `Boolean` | `false` | Recursively pull transitive schema dependencies |
| `apicurioPullWarnOnStaleVersions` | `Boolean` | `true` | Warn when a declared dependency is pinned to a version older than the registry's latest (one extra registry lookup per pinned dependency) |

### Compatibility Levels

```scala
apicurioCompatibilityLevel := CompatibilityLevel.Backward           // Default
apicurioCompatibilityLevel := CompatibilityLevel.BackwardTransitive
apicurioCompatibilityLevel := CompatibilityLevel.Forward
apicurioCompatibilityLevel := CompatibilityLevel.ForwardTransitive
apicurioCompatibilityLevel := CompatibilityLevel.Full
apicurioCompatibilityLevel := CompatibilityLevel.FullTransitive
apicurioCompatibilityLevel := CompatibilityLevel.None
```

### Authentication

The plugin supports Keycloak OAuth2 authentication for secure access to Apicurio Registry in production environments. Authentication is **optional** - you can also use the plugin with unauthenticated registries for local development.

#### Keycloak OAuth2 Configuration

When Apicurio Registry is fronted by Keycloak, configure OAuth2 authentication:

```scala
apicurioKeycloakConfig := Some(keycloak(
  url = "https://keycloak.example.com",
  realm = "apicurio",
  clientId = sys.env.getOrElse("KEYCLOAK_CLIENT_ID", ""),
  clientSecret = sys.env.getOrElse("KEYCLOAK_CLIENT_SECRET", "")
))
```

**How it works:**
- The plugin uses the OAuth2 **client credentials flow**
- Automatically requests and caches access tokens
- Proactively refreshes tokens before expiry (30 seconds buffer)
- Thread-safe token management for concurrent builds
- Each API call includes the token in the `Authorization: Bearer <token>` header

**Keycloak Setup Requirements:**
1. Create a service account client in Keycloak
2. Grant the service account the `sr-admin` or `sr-developer` role
3. Use the client ID and secret in your configuration
4. Store credentials securely (environment variables or secrets management)

**Token Lifecycle:**
- Tokens typically expire every 5-10 minutes
- The plugin requests a new token on first use
- Tokens are cached and reused until near expiry
- Automatic refresh ensures seamless operation

#### Unauthenticated Access

For local development or open registries without authentication:

```scala
apicurioKeycloakConfig := None  // Default - no authentication
```

#### Environment Variables Pattern

**Recommended approach for managing credentials:**

```scala
// build.sbt
apicurioKeycloakConfig := {
  for {
    url          <- sys.env.get("KEYCLOAK_URL")
    realm        <- sys.env.get("KEYCLOAK_REALM")
    clientId     <- sys.env.get("KEYCLOAK_CLIENT_ID")
    clientSecret <- sys.env.get("KEYCLOAK_CLIENT_SECRET")
  } yield keycloak(url, realm, clientId, clientSecret)
}
```

Then set environment variables:
```bash
export KEYCLOAK_URL="https://keycloak.example.com"
export KEYCLOAK_REALM="apicurio"
export KEYCLOAK_CLIENT_ID="apicurio-client"
export KEYCLOAK_CLIENT_SECRET="your-secret-here"

sbt apicurioPublish
```

**CI/CD Integration:**
Store credentials as secrets in your CI/CD platform (GitHub Secrets, GitLab CI Variables, etc.) and inject them as environment variables.

#### Complete Example with Environment Variables

Here's a complete example configuration:

```scala
// build.sbt
apicurioRegistryHost := "registry.example.com"
apicurioGroupId := "com.example.myservice"

// Optional URL components (shown with defaults)
// apicurioRegistryScheme := "https"
// apicurioRegistryPort := None  // uses 443 for https, 80 for http

apicurioKeycloakConfig := Some(keycloak(
  url = "https://keycloak.example.com",
  realm = "registry",
  clientId = "my-client-id",
  clientSecret = sys.env.getOrElse("KEYCLOAK_CLIENT_SECRET", "")
))
```

Set the secret as an environment variable:
```bash
export KEYCLOAK_CLIENT_SECRET="your-secret-here"
sbt apicurioPublish
```

For GitHub Actions, add the secret to your repository and reference it:
```yaml
- name: Publish Schemas
  env:
    KEYCLOAK_CLIENT_SECRET: ${{ secrets.APICURIO_CLIENT_SECRET }}
  run: sbt apicurioPublish
```

## Usage

### Publishing Schemas

The `apicurioPublish` task discovers and publishes schemas to the registry:

```bash
sbt apicurioPublish
```

**How it works:**
1. Discovers all schema files in configured paths
2. Computes hash of each schema
3. Compares with latest version in registry
4. Checks compatibility if schema has changed
5. Creates new artifact or version if needed
6. Skips unchanged schemas

**Integration with CI/CD:**

```scala
// In build.sbt
val publishSchemas = taskKey[Unit]("Publish schemas in CI")

publishSchemas := {
  if (sys.env.contains("CI")) {
    apicurioPublish.value
  } else {
    streams.value.log.info("Skipping schema publish outside CI")
  }
}

// Add to your release/deploy task
publish := {
  publishSchemas.value
  publish.value
}
```

### Pulling Schema Dependencies

Declare dependencies on schemas from other services using the `schema` helper method:

```scala
apicurioPullDependencies := Seq(
  schema("com.example.catalog", "CatalogItemCreated", "latest"),
  schema("com.example.catalog", "CatalogItemUpdated", "latest"),
  schema("com.example.tenant", "TenantCreated", "3"),
  schema("com.example.pricing", "PriceChanged", "2")
)
```

`latest` is the newest version, as the registry's `latest` branch gives it.

**Note:** The `schema` helper method is used instead of the `%` operator to avoid conflicts with SBT's built-in library dependency operators.

Schemas are automatically pulled before compilation starts:

```bash
sbt compile  # Automatically pulls dependencies first
```

> **sbt 2 caching caveat:** to guarantee `apicurioPull` runs before *every* compile, enabling this
> plugin opts your project's `Compile / compile` task out of sbt 2's local/remote action cache. (Zinc
> incremental compilation is unaffected — only the Bazel-style action cache is.) This is required by
> sbt 2's task-caching model: a redefined `compile` cannot be action-cached here, and if it could, a
> cache hit would skip the pull entirely. If your CI relies on the action cache for `compile`, expect
> projects that enable this plugin to recompile rather than restore that task from cache.

**Manual pull:**

```bash
sbt apicurioPull
```

Downloaded schemas are saved to `target/schemas` (or configured output directory) organized by group:

```
target/schemas/
├── com/example/catalog/
│   ├── CatalogItemCreated.json
│   └── CatalogItemUpdated.json
└── com/example/tenant/
    └── TenantCreated.json
```

#### Recursive Dependency Pulling

By default, only the explicitly declared schema dependencies are pulled. To also pull their transitive dependencies (schemas that your dependencies reference), enable recursive pulling:

```scala
apicurioPullRecursive := true
```

**Example:**
- You declare a dependency on `OrderPlaced` schema
- `OrderPlaced` references `Customer` schema
- `Customer` references `Address` schema

With `apicurioPullRecursive := false` (default): Only `OrderPlaced` is pulled

With `apicurioPullRecursive := true`: All three schemas (`OrderPlaced`, `Customer`, and `Address`) are pulled recursively

#### Version Resolution and Stale-Pin Warnings

`"latest"` is resolved to the highest version using **Semantic Versioning** precedence (e.g. `10.0.0` is newer than `9.0.0`, and `3.10.0` is newer than `3.2.0`), not a lexicographic string comparison.

When a dependency is pinned to a concrete version older than the registry's latest, `apicurioPull` emits a warning so you can decide whether to update. The check runs one extra registry lookup per pinned dependency (dependencies on `"latest"` incur none).

Because `apicurioPull` runs before **every** `compile` (not only clean builds), each pinned dependency costs one registry round-trip on every compile in a tight edit/compile loop. To avoid that latency, pin to `"latest"` (which needs no lookup) or disable the check:

```scala
apicurioPullWarnOnStaleVersions := false
```

> **Note on non-semver version labels:** Version strings that are not valid semantic versions (e.g. `release-2`, custom tags) are ordered *below* every valid semantic version, so a registry mixing semver and non-semver labels for the same artifact will treat the highest semver version as latest. If your registry relies on non-semver labels, review your pinned versions after upgrading to this release.

### Custom Schema Locations

```scala
apicurioSchemaPaths := Seq(
  sourceDirectory.value / "main" / "schemas",
  sourceDirectory.value / "main" / "events",
  baseDirectory.value / "custom-schemas"
)
```

### Custom Pull Output Directory

```scala
apicurioPullOutputDir := sourceDirectory.value / "main" / "external-schemas"
```

## Schema File Organization

### Artifact Mapping

- **Group ID**: Explicitly configured via `apicurioGroupId`
- **Artifact ID**: Derived from filename (without extension)
  - `UserCreated.avsc` → artifact ID: `UserCreated`
  - `order-placed.json` → artifact ID: `order-placed`
- **Version**: Auto-incremented by Apicurio Registry

### Supported File Types

| Extension | Artifact Type | Description |
|-----------|---------------|-------------|
| `.avsc`, `.avro` | `AVRO` | Avro schema |
| `.proto` | `PROTOBUF` | Protocol Buffers |
| `.json` | `JSON` | JSON Schema |
| `.yaml`, `.yml` | `OPENAPI`/`ASYNCAPI` | OpenAPI or AsyncAPI |

## Tasks

| Task | Description |
|------|-------------|
| `apicurioHelp` | Display comprehensive help and usage information |
| `apicurioPublish` | Publish schemas to Apicurio Registry |
| `apicurioPull` | Pull schema dependencies from registry |
| `apicurioDiscoverSchemas` | Discover and list all schema files |
| `apicurioValidateSettings` | Validate plugin configuration |

## Schema References (Nested Schemas)

The plugin automatically detects and handles schema references for nested/dependent schemas:

```scala
// Schemas with dependencies
src/main/schemas/
├── Address.avsc         // No dependencies
├── Customer.avsc        // References Address
└── Order.avsc           // References Customer
```

**What the plugin does:**

1. **Detects references** in Avro, JSON Schema, and Protobuf schemas
2. **Orders schemas** by dependencies (publishes Address → Customer → Order)
3. **Includes reference metadata** in Apicurio API requests
4. **Validates** for circular dependencies

**Output:**

```bash
$ sbt apicurioPublish

Schema dependencies detected:
  Customer depends on: Address
  Order depends on: Customer
Publishing in dependency order: Address → Customer → Order
✓ Created: Address (AVRO) version 1
✓ Created: Customer (AVRO) version 1
✓ Created: Order (AVRO) version 1
```

**Reference formats:**

- **Avro**: Record type references in fields
- **JSON Schema**: `$ref` with `apicurio://groupId/artifactId` URIs
- **Protobuf**: `import "path/to/schema.proto"` statements

See [SCHEMA_REFERENCES.md](docs/SCHEMA_REFERENCES.md) for complete documentation.

## Complete Example

```scala
// build.sbt
name := "my-service"
organization := "com.example"

enablePlugins(ApicurioPlugin)

// Required Apicurio settings
apicurioRegistryHost := "registry.example.com"
apicurioGroupId := "com.example.myservice"

// Optional URL components (using defaults)
// apicurioRegistryScheme := "https"
// apicurioRegistryPort := None

// Keycloak OAuth2 authentication (optional, for production environments)
apicurioKeycloakConfig := {
  for {
    url          <- sys.env.get("KEYCLOAK_URL")
    realm        <- sys.env.get("KEYCLOAK_REALM")
    clientId     <- sys.env.get("KEYCLOAK_CLIENT_ID")
    clientSecret <- sys.env.get("KEYCLOAK_CLIENT_SECRET")
  } yield keycloak(url, realm, clientId, clientSecret)
}

// Optional settings
apicurioCompatibilityLevel := CompatibilityLevel.Backward
apicurioSchemaPaths := Seq(
  sourceDirectory.value / "main" / "schemas"
)

// Pull dependencies from other services using the schema helper
apicurioPullDependencies := Seq(
  schema("com.example.catalog", "CatalogItemCreated", "latest"),
  schema("com.example.order", "OrderPlaced", "latest"),
  schema("com.example.customer", "CustomerUpdated", "5")
)

// Optional: Recursively pull transitive dependencies
apicurioPullRecursive := true

// Optional: Hook into CI/CD
val publishSchemasInCI = taskKey[Unit]("Publish schemas in CI environment")
publishSchemasInCI := {
  if (sys.env.get("CI").contains("true")) {
    streams.value.log.info("Publishing schemas to Apicurio Registry")
    apicurioPublish.value
  }
}
```

## Environment Variables

You can use environment variables for sensitive configuration:

```scala
// Registry host
apicurioRegistryHost := sys.env.getOrElse("APICURIO_REGISTRY_HOST", "registry.example.com")

// Scheme and port for different environments
apicurioRegistryScheme := sys.env.getOrElse("APICURIO_REGISTRY_SCHEME", "https")
apicurioRegistryPort := sys.env.get("APICURIO_REGISTRY_PORT").map(_.toInt)

// Keycloak OAuth2 authentication
apicurioKeycloakConfig := {
  for {
    url          <- sys.env.get("KEYCLOAK_URL")
    realm        <- sys.env.get("KEYCLOAK_REALM")
    clientId     <- sys.env.get("KEYCLOAK_CLIENT_ID")
    clientSecret <- sys.env.get("KEYCLOAK_CLIENT_SECRET")
  } yield keycloak(url, realm, clientId, clientSecret)
}
```

**CI/CD Example:**

```bash
export APICURIO_REGISTRY_HOST="registry.prod.example.com"
export APICURIO_REGISTRY_SCHEME="https"
# APICURIO_REGISTRY_PORT not set - uses default 443 for https
export KEYCLOAK_URL="https://keycloak.prod.example.com"
export KEYCLOAK_REALM="registry"
export KEYCLOAK_CLIENT_ID="github-actions"
export KEYCLOAK_CLIENT_SECRET="your-client-secret"
sbt apicurioPublish
```

## Workflow Examples

### Development Workflow

1. Create or modify schema files in `src/main/schemas/`
2. Test locally: `sbt compile test`
3. Validate schemas: `sbt apicurioValidateSettings`
4. Commit changes to version control
5. CI/CD publishes schemas automatically

### CI/CD Integration

```yaml
# GitHub Actions example
- name: Publish Schemas
  env:
    APICURIO_API_KEY: ${{ secrets.APICURIO_API_KEY }}
    APICURIO_URL: https://registry.prod.example.com
  run: sbt apicurioPublish
```

### Inter-Service Dependencies

**Service A** (produces events):
```scala
// Service A: catalog-svc
apicurioGroupId := "com.example.catalog"
// Schemas: src/main/schemas/CatalogItemCreated.avsc
```

**Service B** (consumes events):
```scala
// Service B: order-svc
apicurioGroupId := "com.example.order"
apicurioPullDependencies := Seq(
  schema("com.example.catalog", "CatalogItemCreated", "latest")
)
// Pulled to: target/schemas/com/example/catalog/CatalogItemCreated.json
```

## Troubleshooting

### "apicurioGroupId is not set"

The plugin requires explicit group ID configuration. Add to your `build.sbt`:

```scala
apicurioGroupId := "com.example.myservice"
```

### "Artifact not found" when pulling

Ensure the artifact exists in the registry and the group/artifact IDs are correct. Check:
- Registry URL is correct
- API key has read permissions
- Artifact was previously published

### Compatibility check failures

If publishing fails due to compatibility:
1. Review your compatibility level setting
2. Check the schema changes against compatibility rules
3. Consider using a less strict compatibility level (e.g., `NONE` for development)

### Schemas not discovered

Check that:
- Schema files have supported extensions (`.avsc`, `.proto`, `.json`, `.yaml`, `.yml`)
- `apicurioSchemaPaths` points to correct directories
- Files are not in `.gitignore` or otherwise excluded

## Development

### Building the plugin

```bash
sbt compile
```

### Testing locally

```bash
sbt publishLocal
```

Then in another project:

```scala
// project/plugins.sbt
addSbtPlugin("org.scalateams" % "sbt-apicurio" % "<version>")
```

## Requirements

- sbt 2.x (built/tested against 2.0.3)
- JDK 17+
- Apicurio Registry 3.x
- Scala 3.8.4 (the plugin's own build; sbt plugins compile against sbt's own Scala version, so this does not constrain the Scala version of consuming projects)

> sbt 1.x users: use the 0.3.x release line (the final sbt 1.x-compatible line); it will not receive new features.

## CI/CD

This project uses modern CI/CD automation:

- **GitHub Actions**: Runs tests on JDK 17 and handles automated releases
- **Scala Steward**: Automated dependency updates via [@scala-steward](https://github.com/scala-steward-org/scala-steward)
- **Mergify**: Auto-merges dependency updates that pass CI
- **sbt-ci-release**: Automated publishing to Maven Central on git tag push

### Automated Dependency Updates

This project uses [Scala Steward](https://github.com/scala-steward-org/scala-steward) to keep dependencies up to date. Scala Steward will:
- Automatically create pull requests for dependency updates
- Update dependencies weekly
- Group related dependencies together (e.g., all Circe modules)
- Apply custom labels for easy identification

Patch updates that pass CI are automatically merged via Mergify. Minor and major updates require manual review.

## Contributing

Contributions are welcome! Here's how you can help:

### Reporting Issues

- Use the [GitHub issue tracker](https://github.com/scalateams/sbt-apicurio/issues)
- Check if the issue already exists before creating a new one
- Provide detailed reproduction steps and environment information

### Submitting Pull Requests

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Make your changes
4. Run tests: `sbt test`
5. Commit your changes (`git commit -m 'Add amazing feature'`)
6. Push to the branch (`git push origin feature/amazing-feature`)
7. Open a Pull Request

### Code Style

- Follow standard Scala conventions
- Use ScalaFmt for formatting (if configured)
- Write tests for new functionality
- Update documentation as needed

### Development Setup

```bash
# Clone the repository
git clone https://github.com/scalateams/sbt-apicurio.git
cd sbt-apicurio

# Build the project
sbt compile

# Run tests
sbt test

# Publish locally for testing
sbt publishLocal
```

## Releases

This project uses automated releases to Maven Central via [sbt-ci-release](https://github.com/sbt/sbt-ci-release).

- **Releases** are triggered by pushing git tags (e.g., `v0.1.0`)
- **Snapshots** are published on every commit to `main`
- Versions follow [Semantic Versioning](https://semver.org/)

For maintainers, see [RELEASE.md](docs/RELEASE.md) for detailed release instructions.

## License

This project is licensed under the Apache License 2.0 - see the [LICENSE](LICENSE) file for details.

Copyright 2025 ScalaTeams

## Support

For issues or questions, please open an issue on the [GitHub issue tracker](https://github.com/scalateams/sbt-apicurio/issues).
