/* (C) 2026 */
/* SPDX-License-Identifier: Apache-2.0 */
package com.fizzpod.gradle.plugins.githubrelease

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import spock.lang.Specification
import spock.lang.TempDir

class GithubReleaseConfigurationCacheSpec extends Specification {

    @TempDir
    File testProjectDir

    MockWebServer server

    def setup() {
        server = new MockWebServer()
        server.start()
        new File(testProjectDir, 'settings.gradle').text = "rootProject.name = 'cc-test-project'\n"
    }

    def cleanup() {
        server.close()
    }

    private String getBaseUrl() {
        def url = server.url('').toString()
        return url.endsWith('/') ? url.substring(0, url.length() - 1) : url
    }

    private void enqueueReleaseCreationResponses() {
        server.enqueue(new MockResponse.Builder()
            .code(200)
            .setHeader('Content-Type', 'application/json')
            .body('{"default_branch": "main"}')
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(404)
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(200)
            .setHeader('Content-Type', 'application/json')
            .body('[]')
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(201)
            .setHeader('Content-Type', 'application/json')
            .body('{"id": 999, "tag_name": "v1.2.3", "upload_url": "' + getBaseUrl() + '/upload{?name,label}"}')
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(201)
            .build())
    }

    private void enqueueDryRunResponses() {
        server.enqueue(new MockResponse.Builder()
            .code(200)
            .setHeader('Content-Type', 'application/json')
            .body('{"default_branch": "main"}')
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(404)
            .build())
        server.enqueue(new MockResponse.Builder()
            .code(200)
            .setHeader('Content-Type', 'application/json')
            .body('[]')
            .build())
    }

    def "githubRelease works with configuration cache and build cache using closures capturing project and jar outputs"() {
        given:
        new File(testProjectDir, 'src/main/java').mkdirs()
        new File(testProjectDir, 'src/main/java/Hello.java').text = 'public class Hello {}'
        new File(testProjectDir, 'build.gradle').text = """
            plugins {
                id 'java'
                id 'com.fizzpod.github-release'
            }

            version = '1.2.3'

            githubRelease {
                token = 'test-token'
                apiEndpoint = '${getBaseUrl()}'
                repo = 'owner/repo'
                tagName = { 'v' + project.version }
                releaseName = { 'Release ' + project.version }
                body = "Release for \${project.version}"
                generateReleaseNotes = false
                draft = false
                dryRun = false
                headers = ['X-Release-Version': "\${project.version}"]
                releaseAssets = { ->
                    jar.outputs.files
                }
            }
        """.stripIndent()

        enqueueReleaseCreationResponses()

        when:
        def firstResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache', '--build-cache')
            .build()

        then:
        firstResult.task(':jar').outcome == TaskOutcome.SUCCESS
        firstResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        firstResult.output.contains('Configuration cache entry stored.')

        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        RecordedRequest firstCreate = server.takeRequest()
        firstCreate.method == 'POST'
        firstCreate.url.encodedPath() == '/repos/owner/repo/releases'
        firstCreate.headers.get('X-Release-Version') == '1.2.3'
        firstCreate.body.utf8().contains('"tag_name":"v1.2.3"')
        firstCreate.body.utf8().contains('"name":"Release 1.2.3"')

        RecordedRequest firstUpload = server.takeRequest()
        firstUpload.method == 'POST'
        firstUpload.url.encodedPath() == '/upload'
        firstUpload.url.queryParameter('name') == 'cc-test-project-1.2.3.jar'

        when:
        enqueueReleaseCreationResponses()
        def secondResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache', '--build-cache')
            .build()

        then:
        secondResult.output.contains('Reusing configuration cache.')
        secondResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS

        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        RecordedRequest secondCreate = server.takeRequest()
        secondCreate.method == 'POST'
        secondCreate.url.encodedPath() == '/repos/owner/repo/releases'
        secondCreate.headers.get('X-Release-Version') == '1.2.3'
        secondCreate.body.utf8().contains('"tag_name":"v1.2.3"')
        secondCreate.body.utf8().contains('"name":"Release 1.2.3"')

        RecordedRequest secondUpload = server.takeRequest()
        secondUpload.method == 'POST'
        secondUpload.url.encodedPath() == '/upload'
        secondUpload.url.queryParameter('name') == 'cc-test-project-1.2.3.jar'
    }

    def "githubRelease works with configuration cache using providers, client closure, and releaseAssets DSL"() {
        given:
        new File(testProjectDir, 'asset.txt').text = 'sample asset'
        new File(testProjectDir, 'build.gradle').text = """
            plugins {
                id 'com.fizzpod.github-release'
            }

            githubRelease {
                token = providers.provider { 'provider-token' }
                apiEndpoint = '${getBaseUrl()}'
                repo = 'owner/repo'
                tagName = providers.provider { 'v2.0.0' }
                releaseName = 'Release 2.0.0'
                client = { builder ->
                    builder.followRedirects(false)
                }
                releaseAssets { ->
                    files('asset.txt')
                }
                dryRun = true
            }
        """.stripIndent()

        enqueueDryRunResponses()

        when:
        def firstResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        firstResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        firstResult.output.contains('Configuration cache entry stored.')
        firstResult.output.contains('DryRun:')
        firstResult.output.contains('********')
        !firstResult.output.contains('provider-token')

        when:
        enqueueDryRunResponses()
        def secondResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        secondResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        secondResult.output.contains('Reusing configuration cache.')
        secondResult.output.contains('DryRun:')
        secondResult.output.contains('********')
        !secondResult.output.contains('provider-token')
    }

    def "githubRelease preserves task dependencies for task-output providers under configuration cache"() {
        given:
        new File(testProjectDir, 'build.gradle').text = """
            plugins {
                id 'com.fizzpod.github-release'
            }

            abstract class GenerateNotesTask extends DefaultTask {
                @OutputFile
                abstract RegularFileProperty getOutputFile()

                @TaskAction
                void generate() {
                    outputFile.get().asFile.text = 'Generated body from task'
                }
            }

            abstract class GenerateAssetTask extends DefaultTask {
                @OutputFile
                abstract RegularFileProperty getOutputFile()

                @TaskAction
                void generate() {
                    outputFile.get().asFile.text = 'asset bytes'
                }
            }

            def generateNotes = tasks.register('generateNotes', GenerateNotesTask) {
                outputFile = layout.buildDirectory.file('generated-notes.txt')
            }

            def generateAsset = tasks.register('generateAsset', GenerateAssetTask) {
                outputFile = layout.buildDirectory.file('generated-asset.txt')
            }

            githubRelease {
                token = 'test-token'
                apiEndpoint = '${getBaseUrl()}'
                repo = 'owner/repo'
                tagName = providers.provider { 'v3.0.0' }
                releaseName = providers.provider { 'Release 3.0.0' }
                body = generateNotes.flatMap { it.outputFile }.map { it.asFile.text }
                draft = providers.provider { false }
                headers = providers.provider { ['X-From-Provider': 'yes'] }
                releaseAssets = generateAsset.flatMap { it.outputFile }
            }
        """.stripIndent()

        enqueueReleaseCreationResponses()

        when:
        def firstResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        firstResult.task(':generateNotes').outcome == TaskOutcome.SUCCESS
        firstResult.task(':generateAsset').outcome == TaskOutcome.SUCCESS
        firstResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        firstResult.output.contains('Configuration cache entry stored.')

        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        RecordedRequest firstCreate = server.takeRequest()
        firstCreate.method == 'POST'
        firstCreate.url.encodedPath() == '/repos/owner/repo/releases'
        firstCreate.headers.get('X-From-Provider') == 'yes'
        firstCreate.body.utf8().contains('"body":"Generated body from task"')

        RecordedRequest firstUpload = server.takeRequest()
        firstUpload.method == 'POST'
        firstUpload.url.encodedPath() == '/upload'
        firstUpload.url.queryParameter('name') == 'generated-asset.txt'

        when:
        enqueueReleaseCreationResponses()
        def secondResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        secondResult.output.contains('Reusing configuration cache.')
        secondResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS

        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        RecordedRequest secondCreate = server.takeRequest()
        secondCreate.method == 'POST'
        secondCreate.url.encodedPath() == '/repos/owner/repo/releases'
        secondCreate.headers.get('X-From-Provider') == 'yes'
        secondCreate.body.utf8().contains('"body":"Generated body from task"')

        RecordedRequest secondUpload = server.takeRequest()
        secondUpload.method == 'POST'
        secondUpload.url.encodedPath() == '/upload'
        secondUpload.url.queryParameter('name') == 'generated-asset.txt'
    }

    def "githubRelease handles absent releaseAssets provider under configuration cache"() {
        given:
        new File(testProjectDir, 'build.gradle').text = """
            plugins {
                id 'com.fizzpod.github-release'
            }

            githubRelease {
                token = 'test-token'
                apiEndpoint = '${getBaseUrl()}'
                repo = 'owner/repo'
                tagName = 'v3.1.0'
                releaseName = 'Release 3.1.0'
                releaseAssets = providers.provider { null }
                dryRun = true
            }
        """.stripIndent()

        enqueueDryRunResponses()

        when:
        def firstResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        firstResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        firstResult.output.contains('Configuration cache entry stored.')
        firstResult.output.contains('DryRun:')

        when:
        enqueueDryRunResponses()
        def secondResult = GradleRunner.create()
            .withProjectDir(testProjectDir)
            .withPluginClasspath()
            .withArguments('githubRelease', '--configuration-cache')
            .build()

        then:
        secondResult.task(':githubRelease').outcome == TaskOutcome.SUCCESS
        secondResult.output.contains('Reusing configuration cache.')
        secondResult.output.contains('DryRun:')
    }
}
