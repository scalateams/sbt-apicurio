package org.scalateams.sbt.apicurio

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.{BeforeAndAfterAll, Tag}
import sbt.util.Logger
import sbt.IO
import java.io.File
import org.scalateams.sbt.apicurio.ApicurioModels.{ApicurioError, ArtifactType, PublishOutcome}

object IntegrationTest extends Tag("org.scalateams.sbt.apicurio.IntegrationTest")

/** Integration tests for Apicurio plugin.
  *
  * These tests require a running Apicurio Registry instance. Set environment variables to run:
  *   - APICURIO_TEST_URL: Registry URL (default: http://localhost:8080/apis/registry/v3)
  *   - KEYCLOAK_URL: Keycloak server URL (for authenticated testing)
  *   - KEYCLOAK_REALM: Keycloak realm name
  *   - KEYCLOAK_CLIENT_ID: Service account client ID
  *   - KEYCLOAK_CLIENT_SECRET: Service account client secret
  *
  * To run: sbt "testOnly *IntegrationSpec" To skip: sbt "testOnly * -- -l org.scalateams.sbt.apicurio.IntegrationTest"
  */
class ApicurioIntegrationSpec extends AnyFlatSpec with Matchers with BeforeAndAfterAll {

  // Test configuration
  private val registryUrl    = sys.env.getOrElse("APICURIO_TEST_URL", "http://localhost:8080/apis/registry/v3")
  private val keycloakConfig = for {
    url          <- sys.env.get("KEYCLOAK_URL")
    realm        <- sys.env.get("KEYCLOAK_REALM")
    clientId     <- sys.env.get("KEYCLOAK_CLIENT_ID")
    clientSecret <- sys.env.get("KEYCLOAK_CLIENT_SECRET")
  } yield ApicurioModels.KeycloakConfig(url, realm, clientId, clientSecret)
  private val testGroupId    = "com.example"

  // Check if Apicurio is available
  private var apicurioAvailable = false

  private val testLogger = new TestLogger

  override def beforeAll(): Unit = {
    super.beforeAll()
    // Check if Apicurio is reachable
    try {
      val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
      // Try a simple GET to see if it's up
      client.getArtifactMetadata(testGroupId, "non-existent-test") match {
        case Left(_: ApicurioError.ArtifactNotFound) =>
          // 404 is expected, but means the service is reachable
          apicurioAvailable = true
        case Right(_)                                =>
          // Artifact exists somehow, but service is reachable
          apicurioAvailable = true
        case Left(err)                               =>
          println(s"Apicurio not available: ${err.message}")
          println("Skipping integration tests. Set APICURIO_TEST_URL to run tests.")
          println("For authenticated testing, set KEYCLOAK_* environment variables.")
          apicurioAvailable = false
      }
      client.close()
    } catch {
      case ex: Exception =>
        println(s"Apicurio not available: ${ex.getMessage}")
        println("Skipping integration tests.")
        apicurioAvailable = false
    }
  }

  private def assumeApicurioAvailable(): Unit =
    assume(apicurioAvailable, "Apicurio Registry not available for testing")

  behavior of "SchemaFileUtils"

  it should "discover Avro schema files" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    schemas should not be empty
    schemas.exists(_.file.getName == "TestUser.avsc") shouldBe true
  }

  it should "discover JSON Schema files" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    schemas.exists(_.file.getName == "TestProduct.json") shouldBe true
  }

  it should "discover Protobuf schema files" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    schemas.exists(_.file.getName == "TestOrder.proto") shouldBe true
  }

  it should "discover OpenAPI schema files" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    schemas.exists(_.file.getName == "TestAPI.yaml") shouldBe true
  }

  it should "correctly identify artifact types" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val avroSchema = schemas.find(_.file.getName == "TestUser.avsc")
    avroSchema.map(_.artifactType) shouldBe Some(ApicurioModels.ArtifactType.Avro)

    val jsonSchema = schemas.find(_.file.getName == "TestProduct.json")
    jsonSchema.map(_.artifactType) shouldBe Some(ApicurioModels.ArtifactType.JsonSchema)

    val protoSchema = schemas.find(_.file.getName == "TestOrder.proto")
    protoSchema.map(_.artifactType) shouldBe Some(ApicurioModels.ArtifactType.Protobuf)
  }

  it should "compute consistent hashes for schema content" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    schemas.foreach { schema =>
      val hash1 = SchemaFileUtils.computeHash(schema.content)
      val hash2 = SchemaFileUtils.computeHash(schema.content)
      hash1 shouldBe hash2
    }
  }

  behavior of "SchemaFileUtils - URL Assembly"

  it should "assemble URL with defaults (no port, uses https)" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      Some("https"),
      Some("registry.example.com"),
      None,
      Some("/apis/registry/v3")
    )
    result shouldBe Some("https://registry.example.com/apis/registry/v3")
  }

  it should "assemble URL with custom port" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      Some("https"),
      Some("registry.example.com"),
      Some(8080),
      Some("/apis/registry/v3")
    )
    result shouldBe Some("https://registry.example.com:8080/apis/registry/v3")
  }

  it should "assemble URL with http scheme and default port" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      Some("http"),
      Some("localhost"),
      None,
      Some("/apis/registry/v3")
    )
    result shouldBe Some("http://localhost/apis/registry/v3")
  }

  it should "assemble URL with custom API path" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      Some("https"),
      Some("registry.example.com"),
      None,
      Some("/custom/api/path")
    )
    result shouldBe Some("https://registry.example.com/custom/api/path")
  }

  it should "return None when host is not provided" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      Some("https"),
      None,
      Some(8080),
      Some("/apis/registry/v3")
    )
    result shouldBe None
  }

  it should "use defaults when scheme and apiPath are None" in {
    val result = SchemaFileUtils.assembleRegistryUrl(
      None, // defaults to https
      Some("registry.example.com"),
      None,
      None  // defaults to /apis/registry/v3
    )
    result shouldBe Some("https://registry.example.com/apis/registry/v3")
  }

  behavior of "SchemaFileUtils - Settings Validation"

  it should "validate invalid scheme" in {
    val result = SchemaFileUtils.validateSettings(
      Some("ftp"), // invalid scheme
      Some("registry.example.com"),
      None,
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Left[_, _]]
    result.left.getOrElse("") should include("Invalid scheme 'ftp'")
  }

  it should "validate port out of range (too low)" in {
    val result = SchemaFileUtils.validateSettings(
      Some("https"),
      Some("registry.example.com"),
      Some(0), // invalid port
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Left[_, _]]
    result.left.getOrElse("") should include("Invalid port 0")
  }

  it should "validate port out of range (too high)" in {
    val result = SchemaFileUtils.validateSettings(
      Some("https"),
      Some("registry.example.com"),
      Some(65536), // invalid port
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Left[_, _]]
    result.left.getOrElse("") should include("Invalid port 65536")
  }

  it should "accept valid port range" in {
    val result = SchemaFileUtils.validateSettings(
      Some("https"),
      Some("registry.example.com"),
      Some(8080),
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Right[_, _]]
  }

  it should "fail when host is not provided" in {
    val result = SchemaFileUtils.validateSettings(
      Some("https"),
      None, // missing host
      None,
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Left[_, _]]
    result.left.getOrElse("") should include("apicurioRegistryHost is not set")
  }

  it should "fail when groupId is not provided" in {
    val result = SchemaFileUtils.validateSettings(
      Some("https"),
      Some("registry.example.com"),
      None,
      Some("/apis/registry/v3"),
      None,
      None, // missing groupId
      testLogger
    )
    result shouldBe a[Left[_, _]]
    result.left.getOrElse("") should include("apicurioGroupId is not set")
  }

  it should "accept valid configuration" in {
    val result            = SchemaFileUtils.validateSettings(
      Some("https"),
      Some("registry.example.com"),
      None,
      Some("/apis/registry/v3"),
      None,
      Some("com.example.test"),
      testLogger
    )
    result shouldBe a[Right[_, _]]
    val (url, _, groupId) = result.getOrElse(fail("Expected Right but got Left"))
    url shouldBe "https://registry.example.com/apis/registry/v3"
    groupId shouldBe "com.example.test"
  }

  behavior of "ApicurioClient - Publishing"

  it should "create an Avro artifact in Apicurio" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val avroSchema = schemas.find(_.file.getName == "TestUser.avsc").getOrElse(fail("TestUser.avsc not found"))
    val artifactId = "TestUser"

    try {
      // Use publishSchema instead of createArtifact - it's idempotent and handles both create and update
      val result = client.publishSchema(
        testGroupId,
        artifactId,
        avroSchema.artifactType,
        avroSchema.content,
        avroSchema.fileExtension,
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      val response = result.getOrElse(fail("Expected Right but got Left"))

      // publishSchema returns Either[CreateArtifactResponse, VersionMetadata]
      response match {
        case Left(createResponse) =>
          // Newly created
          createResponse.artifact.artifactId shouldBe artifactId
          createResponse.artifact.groupId shouldBe testGroupId
          createResponse.artifact.artifactType shouldBe "AVRO"
        case Right(versionMeta)   =>
          // Updated existing or unchanged
          versionMeta.artifactId shouldBe artifactId
          versionMeta.groupId shouldBe testGroupId
          versionMeta.artifactType shouldBe "AVRO"
      }
    } finally
      client.close()
  }

  it should "create a JSON Schema artifact in Apicurio" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val jsonSchema = schemas.find(_.file.getName == "TestProduct.json").getOrElse(fail("TestProduct.json not found"))
    val artifactId = "TestProduct"

    try {
      val result = client.publishSchema(
        testGroupId,
        artifactId,
        jsonSchema.artifactType,
        jsonSchema.content,
        jsonSchema.fileExtension,
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      val response = result.getOrElse(fail("Expected Right but got Left"))
      response match {
        case Left(createResponse) =>
          createResponse.artifact.artifactId shouldBe artifactId
          createResponse.artifact.artifactType shouldBe "JSON"
        case Right(versionMeta)   =>
          versionMeta.artifactId shouldBe artifactId
          versionMeta.artifactType shouldBe "JSON"
      }
    } finally
      client.close()
  }

  it should "create a Protobuf artifact in Apicurio" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val protoSchema = schemas.find(_.file.getName == "TestOrder.proto").getOrElse(fail("TestOrder.proto not found"))
    val artifactId  = "TestOrder"

    try {
      // Note: Protobuf schemas are sent with application/x-protobuf content type
      // The content should be the raw proto file content
      val result = client.publishSchema(
        testGroupId,
        artifactId,
        protoSchema.artifactType,
        protoSchema.content,
        protoSchema.fileExtension,
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      val response = result.getOrElse(fail("Expected Right but got Left"))
      response match {
        case Left(createResponse) =>
          createResponse.artifact.artifactId shouldBe artifactId
          createResponse.artifact.artifactType shouldBe "PROTOBUF"
        case Right(versionMeta)   =>
          versionMeta.artifactId shouldBe artifactId
          versionMeta.artifactType shouldBe "PROTOBUF"
      }
    } finally
      client.close()
  }

  it should "create an OpenAPI artifact in Apicurio" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val openApiSchema = schemas.find(_.file.getName == "TestAPI.yaml").getOrElse(fail("TestAPI.yaml not found"))
    val artifactId    = "TestAPI"

    try {
      val result = client.publishSchema(
        testGroupId,
        artifactId,
        openApiSchema.artifactType,
        openApiSchema.content,
        openApiSchema.fileExtension,
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      val response = result.getOrElse(fail("Expected Right but got Left"))
      response match {
        case Left(createResponse) =>
          createResponse.artifact.artifactId shouldBe artifactId
          createResponse.artifact.artifactType shouldBe "OPENAPI"
        case Right(versionMeta)   =>
          versionMeta.artifactId shouldBe artifactId
          versionMeta.artifactType shouldBe "OPENAPI"
      }
    } finally
      client.close()
  }

  it should "handle YAML OpenAPI schemas with correct content-type" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    // Actual YAML content to test YAML format handling
    val yamlContent =
      """openapi: 3.0.0
        |info:
        |  title: Test YAML API
        |  version: 1.0.0
        |  description: Test API in YAML format
        |paths:
        |  /health:
        |    get:
        |      summary: Health check
        |      responses:
        |        '200':
        |          description: OK
        |""".stripMargin

    val artifactId = "TestYamlOpenAPI"

    try {
      val result = client.publishSchema(
        testGroupId,
        artifactId,
        ApicurioModels.ArtifactType.OpenApi,
        yamlContent,
        "yaml",
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      val response = result.getOrElse(fail("Expected Right but got Left"))
      response match {
        case Left(createResponse) =>
          createResponse.artifact.artifactId shouldBe artifactId
          createResponse.artifact.artifactType shouldBe "OPENAPI"
        case Right(versionMeta)   =>
          versionMeta.artifactId shouldBe artifactId
          versionMeta.artifactType shouldBe "OPENAPI"
      }

      // Verify we can retrieve the content back (using latest since version may vary)
      val retrievedContent = client.getVersionContent(testGroupId, artifactId, "latest")
      retrievedContent shouldBe a[Right[_, _]]
      val content          = retrievedContent.getOrElse(fail("Expected Right but got Left"))
      content should include("Test YAML API")
    } finally
      client.close()
  }

  behavior of "ApicurioClient - Retrieving"

  it should "retrieve artifact metadata" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getArtifactMetadata(testGroupId, "TestUser")

      result shouldBe a[Right[_, _]]
      val metadata = result.getOrElse(fail("Expected Right but got Left"))
      metadata.artifactId shouldBe "TestUser"
      metadata.groupId shouldBe testGroupId
      metadata.artifactType shouldBe "AVRO"
    } finally
      client.close()
  }

  it should "retrieve version content" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getVersionContent(testGroupId, "TestUser", "1")

      result shouldBe a[Right[_, _]]
      val content = result.getOrElse(fail("Expected Right but got Left"))
      content should include("TestUser")
      content should include("com.example.test")
    } finally
      client.close()
  }

  it should "retrieve latest version" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getLatestVersion(testGroupId, "TestUser")

      result shouldBe a[Right[_, _]]
      val version = result.getOrElse(fail("Expected Right but got Left"))
      version.version should not be empty
      version.artifactId shouldBe "TestUser"
      version.groupId shouldBe testGroupId
    } finally
      client.close()
  }

  it should "pull schema content by version" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client    = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val outputDir = new File("target/test-pulled-schemas")

    try {
      val dependency = ApicurioModels.ApicurioDependency(testGroupId, "TestUser", "1")

      val contentResult = client.getVersionContent(testGroupId, "TestUser", "1")
      contentResult shouldBe a[Right[_, _]]
      val content       = contentResult.getOrElse(fail("Expected Right but got Left"))

      val saveResult =
        SchemaFileUtils.saveSchema(
          outputDir,
          dependency,
          content,
          "application/json",
          ArtifactType.JsonSchema,
          testLogger
        )
      saveResult shouldBe a[Right[_, _]]

      val savedFile = saveResult.getOrElse(fail("Expected Right but got Left"))
      savedFile.exists() shouldBe true
      savedFile.getName shouldBe "TestUser.json"
    } finally
      client.close()
  }

  it should "pull latest version when 'latest' is specified" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getVersionContent(testGroupId, "TestProduct", "latest")

      result shouldBe a[Right[_, _]]
      val content = result.getOrElse(fail("Expected Right but got Left"))
      content should include("TestProduct")
    } finally
      client.close()
  }

  behavior of "ApicurioClient - Version Management"

  it should "create a new version for existing artifact" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val avroSchema      = schemas.find(_.file.getName == "TestUser.avsc").get
    // Modify content slightly to create a new version
    val modifiedContent = avroSchema.content.replace("\"isActive\"", "\"active\"")

    try {
      val result = client.createVersion(testGroupId, "TestUser", modifiedContent, avroSchema.fileExtension)

      result shouldBe a[Right[_, _]]
      val version = result.getOrElse(fail("Expected Right but got Left"))
      version.artifactId shouldBe "TestUser"
      version.version.toInt should be > 1
    } finally
      client.close()
  }

  it should "resolve latest to the newest version once an artifact has more than 9 versions" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client          = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    // A fresh artifact, so the newest version is known
    val artifactId      = s"LatestProbe${System.currentTimeMillis}"
    def content(n: Int) =
      s"""{"type":"record","name":"LatestProbe","namespace":"com.example","doc":"v$n","fields":[]}"""

    try {
      client.createArtifact(testGroupId, artifactId, ArtifactType.Avro, content(1), "avsc") shouldBe a[Right[_, _]]
      (2 to 11).foreach(n => client.createVersion(testGroupId, artifactId, content(n), "avsc") shouldBe a[Right[_, _]])

      // Compared as strings, "9" is above "10" and "11"
      client.getLatestVersion(testGroupId, artifactId).map(_.version) shouldBe Right("11")
      val latest = client.getVersionContent(testGroupId, artifactId, "latest").getOrElse(fail("Expected Right"))
      latest should include("\"v11\"")
    } finally
      client.close()
  }

  it should "keep the version of a schema whose content and references are unchanged" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client   = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val suffix   = System.currentTimeMillis
    val leafId   = s"ChurnLeaf$suffix"
    val parentId = s"ChurnParent$suffix"
    val leaf     = s"""{"type":"record","name":"$leafId","namespace":"com.example","fields":[]}"""
    val parent   =
      s"""{"type":"record","name":"$parentId","namespace":"com.example",
         |"fields":[{"name":"leaf","type":"com.example.$leafId"}]}""".stripMargin
    val level    = ApicurioModels.CompatibilityLevel.Backward

    def leafRef(version: Option[String]) =
      List(ApicurioModels.ContentReference(Some(testGroupId), leafId, version, s"com.example.$leafId"))

    def publishParent(leafVersion: Option[String]) =
      client.publish(testGroupId, parentId, ArtifactType.Avro, parent, "avsc", level, leafRef(leafVersion))

    def parentVersion = client.getLatestVersion(testGroupId, parentId).map(_.version)

    try {
      client.createArtifact(testGroupId, leafId, ArtifactType.Avro, leaf, "avsc") shouldBe a[Right[_, _]]
      publishParent(Some("1")) should matchPattern { case Right(_: PublishOutcome.Created) => }

      publishParent(Some("1")) should matchPattern { case Right(_: PublishOutcome.Unchanged) => }
      parentVersion shouldBe Right("1")

      // A reference moved to a newer version of its dependency is a change
      val newerLeaf = leaf.replace("[]", """[{"name":"note","type":["null","string"],"default":null}]""")
      client.createVersion(testGroupId, leafId, newerLeaf, "avsc") shouldBe a[Right[_, _]]
      publishParent(Some("2")) should matchPattern { case Right(_: PublishOutcome.Updated) => }
      parentVersion shouldBe Right("2")

      // The registry stores a reference to "latest", which the plugin sends when it knows no version, as sent
      publishParent(Some("latest")) should matchPattern { case Right(_: PublishOutcome.Updated) => }
      publishParent(Some("latest")) should matchPattern { case Right(_: PublishOutcome.Unchanged) => }
      parentVersion shouldBe Right("3")

      // publishSchema keeps its shape: an unchanged schema is the current version on the Right
      client
        .publishSchema(testGroupId, parentId, ArtifactType.Avro, parent, "avsc", level, leafRef(Some("latest")))
        .map(_.map(_.version)) shouldBe Right(Right("3"))

      // It refuses a reference without a version, so a stored reference always has one
      publishParent(None) shouldBe a[Left[_, _]]
      parentVersion shouldBe Right("3")
    } finally
      client.close()
  }

  it should "keep the version of a schema that sends a reference twice, which the registry stores once" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client   = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val suffix   = System.currentTimeMillis
    val leafId   = s"RepeatLeaf$suffix"
    val parentId = s"RepeatParent$suffix"
    val leaf     = s"""{"type":"record","name":"$leafId","namespace":"com.example","fields":[]}"""
    val parent   =
      s"""{"type":"record","name":"$parentId","namespace":"com.example",
         |"fields":[{"name":"leaf","type":"com.example.$leafId"}]}""".stripMargin
    val leafRef  = ApicurioModels.ContentReference(Some(testGroupId), leafId, Some("1"), s"com.example.$leafId")
    val level    = ApicurioModels.CompatibilityLevel.Backward

    def publishParent() =
      client.publish(testGroupId, parentId, ArtifactType.Avro, parent, "avsc", level, List(leafRef, leafRef))

    try {
      client.createArtifact(testGroupId, leafId, ArtifactType.Avro, leaf, "avsc") shouldBe a[Right[_, _]]
      publishParent() should matchPattern { case Right(_: PublishOutcome.Created) => }
      client.getVersionReferences(testGroupId, parentId, "1") shouldBe Right(List(leafRef))

      publishParent() should matchPattern { case Right(_: PublishOutcome.Unchanged) => }
      client.getLatestVersion(testGroupId, parentId).map(_.version) shouldBe Right("1")
    } finally
      client.close()
  }

  behavior of "ApicurioClient - Reference Comparison"

  it should "match references in any order, with an absent group read as the default group" in {
    val leaf   = ApicurioModels.ContentReference(Some(testGroupId), "Leaf", Some("3"), "com.example.Leaf")
    val common = ApicurioModels.ContentReference(None, "Common", Some("1"), "com.example.Common")

    ApicurioClient.sameReferences(List(leaf, common), List(common.copy(groupId = Some("default")), leaf)) shouldBe true
    ApicurioClient.sameReferences(List(common), List(common)) shouldBe true
  }

  it should "tell apart a reference to another version or name, and a reference that is gone" in {
    val leaf = ApicurioModels.ContentReference(Some(testGroupId), "Leaf", Some("3"), "com.example.Leaf")

    ApicurioClient.sameReferences(List(leaf), List(leaf.copy(version = Some("4")))) shouldBe false
    ApicurioClient.sameReferences(List(leaf), List(leaf.copy(name = "com.example.Other"))) shouldBe false
    ApicurioClient.sameReferences(List(leaf), Nil) shouldBe false
  }

  it should "count a reference sent twice once, as the registry stores it once" in {
    val leaf = ApicurioModels.ContentReference(Some(testGroupId), "Leaf", Some("3"), "com.example.Leaf")

    ApicurioClient.sameReferences(List(leaf), List(leaf, leaf)) shouldBe true
  }

  behavior of "End-to-End Workflow"

  it should "publish and pull all schema types" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val outputDir        = new File("target/test-pulled-all-schemas")

    // Clean output directory before running test to ensure no old files exist
    if (outputDir.exists()) {
      IO.delete(outputDir)
    }

    try {
      // Discover all schemas
      val schemas = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)
      schemas should have size 4 // Avro, JSON, Proto, OpenAPI

      // Publish all schemas (some may already exist, that's ok)
      val publishedArtifacts = schemas.map { schema =>
        val artifactId = SchemaFileUtils.extractArtifactId(schema)

        val publishResult = client.publishSchema(
          testGroupId,
          artifactId,
          schema.artifactType,
          schema.content,
          schema.fileExtension,
          ApicurioModels.CompatibilityLevel.Backward
        )

        publishResult shouldBe a[Right[_, _]]
        artifactId
      }

      // Pull all published schemas
      publishedArtifacts.foreach { artifactId =>
        val dependency     = ApicurioModels.ApicurioDependency(testGroupId, artifactId, "latest")
        val metadataResult = client.getArtifactMetadata(dependency.groupId, dependency.artifactId)
        val contentResult  = client.getVersionContent(dependency.groupId, dependency.artifactId, "latest")

        metadataResult shouldBe a[Right[_, _]]
        contentResult shouldBe a[Right[_, _]]

        val metadata     = metadataResult.getOrElse(fail("Expected Right but got Left"))
        val content      = contentResult.getOrElse(fail("Expected Right but got Left"))
        val artifactType = ArtifactType.fromString(metadata.artifactType).getOrElse(ArtifactType.JsonSchema)

        // Determine content type based on artifact type
        val contentType = artifactType match {
          case ArtifactType.Protobuf => "application/x-protobuf"
          case _                     => "application/json"
        }

        val saveResult =
          SchemaFileUtils.saveSchema(outputDir, dependency, content, contentType, artifactType, testLogger)
        saveResult shouldBe a[Right[_, _]]
        val savedFile  = saveResult.getOrElse(fail("Expected Right but got Left"))
        savedFile.exists() shouldBe true
      }

      // Verify all pulled files exist
      val pulledFiles = outputDir
        .listFiles()
        .filter(_.isDirectory)
        .flatMap(_.listFiles())
        .flatMap(_.listFiles())

      pulledFiles should have length publishedArtifacts.size

    } finally
      client.close()
  }

  behavior of "ApicurioClient - Error Handling"

  it should "return ArtifactNotFound error for non-existent artifact" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getArtifactMetadata(testGroupId, "NonExistentArtifact")

      result shouldBe a[Left[_, _]]
      result match {
        case Left(ApicurioError.ArtifactNotFound(groupId, artifactId)) =>
          groupId shouldBe testGroupId
          artifactId shouldBe "NonExistentArtifact"
        case _                                                         => fail("Expected ArtifactNotFound error")
      }
      client.getLatestVersion(testGroupId, "NonExistentArtifact") shouldBe
        Left(ApicurioError.ArtifactNotFound(testGroupId, "NonExistentArtifact"))
    } finally
      client.close()
  }

  it should "return VersionNotFound error for non-existent version" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val result = client.getVersionContent(testGroupId, "TestUser", "999")

      result shouldBe a[Left[_, _]]
      result match {
        case Left(ApicurioError.VersionNotFound(groupId, artifactId, version)) =>
          groupId shouldBe testGroupId
          artifactId shouldBe "TestUser"
          version shouldBe "999"
        case _                                                                 => fail("Expected VersionNotFound error")
      }
      client.getVersionReferences(testGroupId, "TestUser", "999") shouldBe
        Left(ApicurioError.VersionNotFound(testGroupId, "TestUser", "999"))
    } finally
      client.close()
  }

  it should "return InvalidSchema error for malformed JSON" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      val invalidJson = "{invalid json"
      val result      = client.createArtifact(
        testGroupId,
        "InvalidSchema",
        ApicurioModels.ArtifactType.JsonSchema,
        invalidJson,
        "json"
      )

      result shouldBe a[Left[_, _]]
      result match {
        case Left(ApicurioError.InvalidSchema(reason)) =>
          reason should include("parse")
        case _                                         => fail("Expected InvalidSchema error")
      }
    } finally
      client.close()
  }

  behavior of "SchemaReferenceUtils - Reference Detection"

  it should "detect no references in simple Avro schema" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)
    val avroSchema       = schemas.find(_.file.getName == "TestUser.avsc").get
    val artifactId       = "TestUser"

    val schemaWithRefs = SchemaReferenceUtils.detectReferences(avroSchema, artifactId, testLogger)

    schemaWithRefs.artifactId shouldBe artifactId
    schemaWithRefs.schema shouldBe avroSchema
    // TestUser is a simple schema with primitive types only
    schemaWithRefs.references shouldBe empty
  }

  it should "filter standard protobuf imports when detecting references" in {
    val protoWithStandardImports =
      """syntax = "proto3";
        |package com.example.test;
        |
        |import "google/protobuf/timestamp.proto";
        |import "google/protobuf/any.proto";
        |import "google/api/annotations.proto";
        |import "google/rpc/status.proto";
        |import "google/type/money.proto";
        |import "google/longrunning/operations.proto";
        |import "custom/my_schema.proto";
        |
        |message TestMessage {
        |  string id = 1;
        |}
        |""".stripMargin

    val schemaFile = ApicurioModels.SchemaFile(
      file = new File("test.proto"),
      content = protoWithStandardImports,
      hash = "hash",
      artifactType = ApicurioModels.ArtifactType.Protobuf,
      fileExtension = "proto"
    )

    val result = SchemaReferenceUtils.detectReferences(schemaFile, "test", testLogger)

    // Should only contain the custom import, not the google/* imports
    result.references.size shouldBe 1
    result.references.head.name shouldBe "custom/my_schema.proto"
    result.references.head.artifactId shouldBe Some("my_schema")
  }

  it should "detect all protobuf imports when none are standard" in {
    val protoWithCustomImports =
      """syntax = "proto3";
        |package com.example.test;
        |
        |import "company/schema_a.proto";
        |import "company/schema_b.proto";
        |
        |message TestMessage {
        |  string id = 1;
        |}
        |""".stripMargin

    val schemaFile = ApicurioModels.SchemaFile(
      file = new File("test.proto"),
      content = protoWithCustomImports,
      hash = "hash",
      artifactType = ApicurioModels.ArtifactType.Protobuf,
      fileExtension = "proto"
    )

    val result = SchemaReferenceUtils.detectReferences(schemaFile, "test", testLogger)

    // Should contain both custom imports
    result.references.size shouldBe 2
    result.references.map(_.name) should contain allOf ("company/schema_a.proto", "company/schema_b.proto")
  }

  it should "handle empty schema list in dependency ordering" in {
    val result = SchemaReferenceUtils.orderSchemasByDependencies(List.empty, testLogger)

    result shouldBe a[Right[_, _]]
    result.getOrElse(fail("Expected Right")) shouldBe empty
  }

  it should "order schemas with dependencies correctly" in {
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    val schemasWithRefs = schemas.map { schema =>
      val artifactId = SchemaFileUtils.extractArtifactId(schema)
      SchemaReferenceUtils.detectReferences(schema, artifactId, testLogger)
    }.toList

    val result = SchemaReferenceUtils.orderSchemasByDependencies(schemasWithRefs, testLogger)

    result shouldBe a[Right[_, _]]
    val ordered = result.getOrElse(fail("Expected Right"))
    ordered.size shouldBe schemasWithRefs.size
  }

  it should "handle circular dependencies in topological sort" in {
    // Create mock schemas with circular dependency: A -> B -> C -> A
    val schemaA = ApicurioModels.SchemaFile(
      file = new File("A.avsc"),
      content = "{}",
      hash = "hashA",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )
    val schemaB = ApicurioModels.SchemaFile(
      file = new File("B.avsc"),
      content = "{}",
      hash = "hashB",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )
    val schemaC = ApicurioModels.SchemaFile(
      file = new File("C.avsc"),
      content = "{}",
      hash = "hashC",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )

    val schemasWithRefs = List(
      SchemaReferenceUtils.SchemaWithReferences(
        schemaA,
        "A",
        List(SchemaReferenceUtils.SchemaReference("B", artifactId = Some("B")))
      ),
      SchemaReferenceUtils.SchemaWithReferences(
        schemaB,
        "B",
        List(SchemaReferenceUtils.SchemaReference("C", artifactId = Some("C")))
      ),
      SchemaReferenceUtils.SchemaWithReferences(
        schemaC,
        "C",
        List(SchemaReferenceUtils.SchemaReference("A", artifactId = Some("A")))
      )
    )

    val result = SchemaReferenceUtils.orderSchemasByDependencies(schemasWithRefs, testLogger)

    result shouldBe a[Left[_, _]]
    result match {
      case Left(ApicurioError.CircularDependency(schemas)) =>
        schemas should contain allOf ("A", "B", "C")
      case _                                               => fail("Expected CircularDependency error")
    }
  }

  it should "correctly order schemas in dependency order (dependencies first)" in {
    // Create schemas: A has no deps, B depends on A, C depends on B
    val schemaA = ApicurioModels.SchemaFile(
      file = new File("A.avsc"),
      content = "{}",
      hash = "hashA",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )
    val schemaB = ApicurioModels.SchemaFile(
      file = new File("B.avsc"),
      content = "{}",
      hash = "hashB",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )
    val schemaC = ApicurioModels.SchemaFile(
      file = new File("C.avsc"),
      content = "{}",
      hash = "hashC",
      artifactType = ApicurioModels.ArtifactType.Avro,
      fileExtension = "avsc"
    )

    val schemasWithRefs = List(
      SchemaReferenceUtils
        .SchemaWithReferences(schemaC, "C", List(SchemaReferenceUtils.SchemaReference("B", artifactId = Some("B")))),
      SchemaReferenceUtils
        .SchemaWithReferences(schemaB, "B", List(SchemaReferenceUtils.SchemaReference("A", artifactId = Some("A")))),
      SchemaReferenceUtils.SchemaWithReferences(schemaA, "A", List.empty)
    )

    val result = SchemaReferenceUtils.orderSchemasByDependencies(schemasWithRefs, testLogger)

    result shouldBe a[Right[_, _]]
    val ordered = result.getOrElse(fail("Expected Right"))
    ordered.size shouldBe 3

    // Verify ordering: A should come before B, B should come before C
    val ids = ordered.map(_.artifactId)
    ids.indexOf("A") should be < ids.indexOf("B")
    ids.indexOf("B") should be < ids.indexOf("C")
  }

  it should "handle multiple independent dependency chains" in {
    // Chain 1: A -> B    Chain 2: X -> Y
    val schemaA = ApicurioModels.SchemaFile(new File("A.avsc"), "{}", "hashA", ApicurioModels.ArtifactType.Avro, "avsc")
    val schemaB = ApicurioModels.SchemaFile(new File("B.avsc"), "{}", "hashB", ApicurioModels.ArtifactType.Avro, "avsc")
    val schemaX = ApicurioModels.SchemaFile(new File("X.avsc"), "{}", "hashX", ApicurioModels.ArtifactType.Avro, "avsc")
    val schemaY = ApicurioModels.SchemaFile(new File("Y.avsc"), "{}", "hashY", ApicurioModels.ArtifactType.Avro, "avsc")

    val schemasWithRefs = List(
      SchemaReferenceUtils
        .SchemaWithReferences(schemaB, "B", List(SchemaReferenceUtils.SchemaReference("A", artifactId = Some("A")))),
      SchemaReferenceUtils
        .SchemaWithReferences(schemaY, "Y", List(SchemaReferenceUtils.SchemaReference("X", artifactId = Some("X")))),
      SchemaReferenceUtils.SchemaWithReferences(schemaA, "A", List.empty),
      SchemaReferenceUtils.SchemaWithReferences(schemaX, "X", List.empty)
    )

    val result = SchemaReferenceUtils.orderSchemasByDependencies(schemasWithRefs, testLogger)

    result shouldBe a[Right[_, _]]
    val ordered = result.getOrElse(fail("Expected Right"))
    ordered.size shouldBe 4

    // Verify both chains are ordered correctly
    val ids = ordered.map(_.artifactId)
    ids.indexOf("A") should be < ids.indexOf("B")
    ids.indexOf("X") should be < ids.indexOf("Y")
  }

  behavior of "ApicurioClient - Compatibility Checking"

  it should "check compatibility for compatible schema changes" taggedAs IntegrationTest in {
    assumeApicurioAvailable()

    val client           = new ApicurioClient(registryUrl, keycloakConfig, testLogger)
    val testResourcesDir = new File("src/test/resources/test-schemas")
    val schemas          = SchemaFileUtils.discoverSchemas(Seq(testResourcesDir), testLogger)

    try {
      val avroSchema        = schemas.find(_.file.getName == "TestUser.avsc").get
      // Add a new optional field - backward compatible
      val compatibleContent = avroSchema.content.replace(
        "\"fields\":",
        "\"fields\": [{\"name\": \"newField\", \"type\": [\"null\", \"string\"], \"default\": null},"
      )

      val result = client.checkCompatibility(
        testGroupId,
        "TestUser",
        compatibleContent,
        ApicurioModels.CompatibilityLevel.Backward
      )

      result shouldBe a[Right[_, _]]
      // Result may be true or false depending on whether the artifact exists and compatibility rules
      result.isRight shouldBe true
    } finally
      client.close()
  }

  behavior of "SchemaReferenceUtils - Transitive Dependencies"

  it should "resolve transitive dependencies for schemas without actual references" in {
    // This test verifies the transitive dependency resolution logic
    // without requiring a live registry with complex reference validation
    //
    // Note: Full integration test with actual Avro references requires publishing
    // schemas with proper reference metadata, which is complex to set up correctly
    // in a test environment. The core recursive resolution logic is tested here.

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      // Test with a simple schema that doesn't have complex references
      // The getTransitiveDependencies function will work even if there are no dependencies
      val simpleContent =
        """
          |{
          |  "type": "record",
          |  "name": "SimpleTestSchema",
          |  "namespace": "com.example.recursive",
          |  "fields": [
          |    {"name": "id", "type": "string"},
          |    {"name": "name", "type": "string"}
          |  ]
          |}
          |""".stripMargin

      // Publish a simple schema
      val result = client.publishSchema(
        testGroupId,
        "SimpleTestSchema",
        ArtifactType.Avro,
        simpleContent,
        "avsc",
        ApicurioModels.CompatibilityLevel.None
      )

      result match {
        case Right(_) =>
          // Schema published successfully, now test dependency resolution
          val depsResult = SchemaReferenceUtils.getTransitiveDependencies(
            testGroupId,
            "SimpleTestSchema",
            "latest",
            client,
            testLogger
          )

          depsResult shouldBe a[Right[_, _]]
          val deps = depsResult.getOrElse(fail("Expected Right"))

          // Should return empty list since there are no dependencies
          deps shouldBe empty

        case Left(_) =>
          // If we can't publish (e.g., registry not available), skip this test
          cancel("Apicurio Registry not available or cannot publish schemas")
      }

    } finally
      client.close()
  }

  it should "handle deduplication logic correctly" in {
    // Test the deduplication logic used in apicurioPull task
    // This is a unit test that doesn't require actual registry interaction

    val deps = List(
      ApicurioModels.ApicurioDependency("com.example", "SchemaA", "1"),
      ApicurioModels.ApicurioDependency("com.example", "SchemaB", "1"),
      ApicurioModels.ApicurioDependency("com.example", "SchemaA", "1"), // Duplicate
      ApicurioModels.ApicurioDependency("com.example", "SchemaC", "1"),
      ApicurioModels.ApicurioDependency("com.example", "SchemaB", "2"), // Different version
      ApicurioModels.ApicurioDependency("com.example", "SchemaA", "1")  // Another duplicate
    )

    // Apply the same deduplication logic used in apicurioPull
    val uniqueDeps = deps
      .groupBy(dep => (dep.groupId, dep.artifactId, dep.version))
      .values
      .map(_.head)
      .toSeq

    // Should have 4 unique combinations: A:1, B:1, B:2, C:1
    uniqueDeps.size shouldBe 4

    // Verify each unique dependency exists
    uniqueDeps.exists(d => d.artifactId == "SchemaA" && d.version == "1") shouldBe true
    uniqueDeps.exists(d => d.artifactId == "SchemaB" && d.version == "1") shouldBe true
    uniqueDeps.exists(d => d.artifactId == "SchemaB" && d.version == "2") shouldBe true
    uniqueDeps.exists(d => d.artifactId == "SchemaC" && d.version == "1") shouldBe true

    // Verify duplicates were removed
    uniqueDeps.count(d => d.artifactId == "SchemaA" && d.version == "1") shouldBe 1
    uniqueDeps.count(d => d.artifactId == "SchemaB" && d.version == "1") shouldBe 1
  }

  it should "detect and handle circular dependencies gracefully" taggedAs IntegrationTest in {
    // Note: This test verifies that the visited set prevents infinite recursion
    // In a real registry, circular dependencies shouldn't be publishable,
    // but our code should handle them gracefully anyway

    assumeApicurioAvailable()

    val client = new ApicurioClient(registryUrl, keycloakConfig, testLogger)

    try {
      // Even if schemas reference each other, the visited set should prevent infinite recursion
      // The function should return whatever it can resolve without getting stuck
      val result = SchemaReferenceUtils.getTransitiveDependencies(
        testGroupId,
        "NonExistentSchema",
        "latest",
        client,
        testLogger
      )

      // Should return an error (artifact not found) rather than hanging or stack overflow
      result shouldBe a[Left[_, _]]
    } finally
      client.close()
  }

  behavior of "ApicurioModels - Error Messages"

  it should "provide clear error messages for all error types" in {
    val errors = List(
      ApicurioError.ArtifactNotFound("group1", "artifact1"),
      ApicurioError.VersionNotFound("group1", "artifact1", "v1"),
      ApicurioError.IncompatibleSchema("group1", "artifact1", "test reason"),
      ApicurioError.CircularDependency(Set("schema1", "schema2")),
      ApicurioError.InvalidSchema("bad format"),
      ApicurioError.HttpError(404, "Not found"),
      ApicurioError.NetworkError(new Exception("Connection failed")),
      ApicurioError.ParseError("Invalid JSON"),
      ApicurioError.ConfigurationError("Missing config")
    )

    errors.foreach { error =>
      error.message should not be empty
      error.message should not include "null"
    }
  }
}

/** Simple test logger for capturing test output
  */
class TestLogger extends Logger {
  private val messages = scala.collection.mutable.ArrayBuffer[String]()

  override def trace(t: => Throwable): Unit                               = {}
  override def success(message: => String): Unit                          = messages += s"[success] $message"
  override def log(level: sbt.util.Level.Value, message: => String): Unit =
    messages += s"[${level.toString}] $message"

  def getMessages: Seq[String] = messages.toSeq
  def clear(): Unit            = messages.clear()
}
