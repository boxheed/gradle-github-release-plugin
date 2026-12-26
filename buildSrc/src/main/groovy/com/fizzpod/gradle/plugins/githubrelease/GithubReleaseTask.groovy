/* (C) 2024-2026 */
/* SPDX-License-Identifier: Apache-2.0 */
package com.fizzpod.gradle.plugins.githubrelease

import static GithubReleaseTaskResolvers.*

import org.apache.tika.Tika
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.Transformer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask

@UntrackedTask(because = "Not worth caching")
public abstract class GithubReleaseTask extends DefaultTask {

    public static final String NAME = GithubReleasePlugin.NAME

    @Internal
    abstract Property<String> getToken()

    @Internal
    abstract Property<String> getAuthorization()

    @Input
    @Optional
    abstract Property<String> getOwner()

    @Input
    @Optional
    abstract Property<String> getRepo()

    @Input
    @Optional
    abstract Property<String> getTagName()

    @Input
    @Optional
    abstract Property<String> getTargetCommitish()

    @Input
    @Optional
    abstract Property<String> getReleaseName()

    @Input
    abstract Property<Boolean> getGenerateReleaseNotes()

    @Input
    @Optional
    abstract Property<String> getBody()

    @Input
    abstract Property<Boolean> getDraft()

    @Input
    abstract Property<Boolean> getPrerelease()

    @InputFiles
    @PathSensitive(PathSensitivity.NAME_ONLY)
    abstract ConfigurableFileCollection getReleaseAssets()

    @Input
    abstract Property<Boolean> getAllowUploadToExisting()

    @Input
    abstract Property<Boolean> getOverwrite()

    @Input
    abstract Property<Boolean> getDryRun()

    @Input
    abstract Property<String> getApiEndpoint()

    @Input
    @Optional
    abstract Property<String> getLogin()

    @Internal
    abstract Property<Closure> getClient()

    @Internal
    abstract MapProperty<String, String> getHeaders()

    private static final Transformer<String, Object> TO_STRING = new ToStringTransformer()
    private static final Transformer<Boolean, Object> TO_BOOLEAN = new ToBooleanTransformer()
    private static final Transformer<Map<String, String>, Object> TO_HEADERS = new ToHeadersTransformer()
    private static final Transformer<Closure, Object> TO_CLIENT = new ToClientTransformer()
    private static final Transformer<List<Object>, Object> TO_SINGLETON_LIST = new ToSingletonListTransformer()

    private static class ToStringTransformer implements Transformer<String, Object> {
        @Override
        String transform(Object value) {
            return value.toString()
        }
    }

    private static class ToBooleanTransformer implements Transformer<Boolean, Object> {
        @Override
        Boolean transform(Object value) {
            return value instanceof Boolean ? (Boolean) value : Boolean.valueOf(value.toString())
        }
    }

    private static class ToHeadersTransformer implements Transformer<Map<String, String>, Object> {
        @Override
        Map<String, String> transform(Object value) {
            return toHeaders(value)
        }
    }

    private static class ToClientTransformer implements Transformer<Closure, Object> {
        @Override
        Closure transform(Object value) {
            return value instanceof Closure ? ((Closure) value).dehydrate() : null
        }
    }

    private static class ToSingletonListTransformer implements Transformer<List<Object>, Object> {
        @Override
        List<Object> transform(Object value) {
            return Collections.singletonList(value)
        }
    }

    static register(Project project) {
        project.getLogger().debug("Registering task {}", NAME)
        def extension = project.extensions.getByType(GithubReleasePluginExtension)
        def providers = project.providers

        def taskProvider = project.tasks.register(NAME, GithubReleaseTask) { GithubReleaseTask task ->
            task.group = GithubReleasePlugin.GROUP
            task.description = 'Creates a release on Github and uploads artefacts'
            task.token.convention(providers.provider { resolveString(extension.token) })
            task.authorization.convention(providers.provider { resolveString(extension.authorization) })
            task.owner.convention(providers.provider { resolveString(extension.owner) })
            task.repo.convention(providers.provider { resolveString(extension.repo) })
            task.tagName.convention(providers.provider { resolveString(extension.tagName) })
            task.targetCommitish.convention(providers.provider { resolveString(extension.targetCommitish) })
            task.releaseName.convention(providers.provider { resolveString(extension.releaseName) })
            task.generateReleaseNotes.convention(providers.provider { resolveBoolean(extension.generateReleaseNotes, false) })
            task.body.convention(providers.provider { resolveString(extension.body) })
            task.draft.convention(providers.provider { resolveBoolean(extension.draft, true) })
            task.prerelease.convention(providers.provider { resolveBoolean(extension.prerelease, false) })
            task.allowUploadToExisting.convention(providers.provider { resolveBoolean(extension.allowUploadToExisting, false) })
            task.overwrite.convention(providers.provider { resolveBoolean(extension.overwrite, false) })
            task.dryRun.convention(providers.provider { resolveBoolean(extension.dryRun, false) })
            task.apiEndpoint.convention(providers.provider { resolveString(extension.apiEndpoint) ?: "https://api.github.com" })
            task.login.convention(providers.provider { resolveString(extension.login) })
            task.headers.convention(providers.provider { resolveHeaders(extension.headers) })
            task.client.convention(providers.provider { resolveClient(extension.client) })
            task.releaseAssets.from(providers.provider { resolveAssets(extension.releaseAssets) })
        }

        project.afterEvaluate {
            taskProvider.configure { GithubReleaseTask task ->
                wireProviderConventions(task, extension)
            }
        }
    }

    private static void wireProviderConventions(GithubReleaseTask task, GithubReleasePluginExtension extension) {
        if (extension.token instanceof Provider) {
            task.token.convention(((Provider) extension.token).map(TO_STRING))
        }
        if (extension.authorization instanceof Provider) {
            task.authorization.convention(((Provider) extension.authorization).map(TO_STRING))
        }
        if (extension.owner instanceof Provider) {
            task.owner.convention(((Provider) extension.owner).map(TO_STRING))
        }
        if (extension.repo instanceof Provider) {
            task.repo.convention(((Provider) extension.repo).map(TO_STRING))
        }
        if (extension.tagName instanceof Provider) {
            task.tagName.convention(((Provider) extension.tagName).map(TO_STRING))
        }
        if (extension.targetCommitish instanceof Provider) {
            task.targetCommitish.convention(((Provider) extension.targetCommitish).map(TO_STRING))
        }
        if (extension.releaseName instanceof Provider) {
            task.releaseName.convention(((Provider) extension.releaseName).map(TO_STRING))
        }
        if (extension.generateReleaseNotes instanceof Provider) {
            task.generateReleaseNotes.convention(((Provider) extension.generateReleaseNotes).map(TO_BOOLEAN).orElse(false))
        }
        if (extension.body instanceof Provider) {
            task.body.convention(((Provider) extension.body).map(TO_STRING))
        }
        if (extension.draft instanceof Provider) {
            task.draft.convention(((Provider) extension.draft).map(TO_BOOLEAN).orElse(true))
        }
        if (extension.prerelease instanceof Provider) {
            task.prerelease.convention(((Provider) extension.prerelease).map(TO_BOOLEAN).orElse(false))
        }
        if (extension.allowUploadToExisting instanceof Provider) {
            task.allowUploadToExisting.convention(((Provider) extension.allowUploadToExisting).map(TO_BOOLEAN).orElse(false))
        }
        if (extension.overwrite instanceof Provider) {
            task.overwrite.convention(((Provider) extension.overwrite).map(TO_BOOLEAN).orElse(false))
        }
        if (extension.dryRun instanceof Provider) {
            task.dryRun.convention(((Provider) extension.dryRun).map(TO_BOOLEAN).orElse(false))
        }
        if (extension.apiEndpoint instanceof Provider) {
            task.apiEndpoint.convention(((Provider) extension.apiEndpoint).map(TO_STRING).orElse("https://api.github.com"))
        }
        if (extension.login instanceof Provider) {
            task.login.convention(((Provider) extension.login).map(TO_STRING))
        }
        if (extension.headers instanceof Provider) {
            task.headers.convention(((Provider) extension.headers).map(TO_HEADERS).orElse([:]))
        }
        if (extension.client instanceof Provider) {
            task.client.convention(((Provider) extension.client).map(TO_CLIENT))
        }
    }

    private static String resolveString(Object value) {
        def resolved = resolve(value)
        return resolved != null ? resolved.toString() : null
    }

    private static Boolean resolveBoolean(Object value, boolean defaultValue) {
        def resolved = resolve(value)
        if (resolved == null) {
            return defaultValue
        }
        return resolved instanceof Boolean ? resolved : Boolean.valueOf(resolved.toString())
    }

    private static Map<String, String> resolveHeaders(Object value) {
        return toHeaders(resolve(value))
    }

    private static Map<String, String> toHeaders(Object resolved) {
        if (!(resolved instanceof Map)) {
            return [:]
        }
        Map<String, String> result = [:]
        resolved.each { k, v ->
            if (k != null && v != null) {
                result[k.toString()] = v.toString()
            }
        }
        return result
    }

    private static Closure resolveClient(Object value) {
        def resolved = value
        if (value instanceof Provider) {
            resolved = value.getOrNull()
        }
        if (resolved instanceof Closure) {
            return ((Closure) resolved).dehydrate()
        }
        return null
    }

    private static Object resolveAssets(Object value) {
        if (value == null) {
            return []
        }
        if (value instanceof Provider) {
            return ((Provider) value).map(TO_SINGLETON_LIST).orElse(Collections.emptyList())
        }
        if (value instanceof Closure) {
            def resolved = ((Closure) value).call()
            if (resolved == null) {
                return []
            }
            if (resolved instanceof Provider) {
                return ((Provider) resolved).map(TO_SINGLETON_LIST).orElse(Collections.emptyList())
            }
            return resolved
        }
        return value
    }

    @TaskAction
    def runTask() {
        def config = [
            token: token.getOrElse(""),
            authorization: authorization.getOrElse(""),
            owner: owner.getOrElse(""),
            repo: repo.getOrElse(""),
            tagName: tagName.getOrElse(""),
            targetCommitish: targetCommitish.getOrElse(""),
            releaseName: releaseName.getOrElse(""),
            generateReleaseNotes: generateReleaseNotes.getOrElse(false),
            body: body.getOrElse(""),
            draft: draft.getOrElse(true),
            prerelease: prerelease.getOrElse(false),
            releaseAssets: releaseAssets,
            allowUploadToExisting: allowUploadToExisting.getOrElse(false),
            overwrite: overwrite.getOrElse(false),
            dryRun: dryRun.getOrElse(false),
            apiEndpoint: apiEndpoint.getOrElse("https://api.github.com"),
            login: login.getOrElse(""),
            client: client.getOrNull(),
            headers: headers.getOrElse([:])
        ]
        def context = [:]
        github(context, config)
        repository(context, config)
        releaseName(context, config)
        tagName(context, config)
        targetCommitish(context, config)
        draft(context, config)
        prerelease(context, config)
        body(context, config)
        allowUploadToExisting(context, config)
        overwrite(context, config)
        dryRun(context, config)
        assets(context, config)
        release(context, config)
        previousRelease(context, config)
        if (config.generateReleaseNotes) {
            def notes = new GithubReleaseNotes(
                toTag: context.tagName,
                fromTag: context.previousTagName,
                token: context.token,
                targetCommitish: context.targetCommitish,
                repoName: context.repoName,
                endpoint: context.endpoint,
                clientConfigurer: context.clientConfigurer,
                customHeaders: context.customHeaders)
                .get()
                
            context.body = context.body + notes.body
            
        }
        if(context.dryRun) {
            println("DryRun:")
            def printedContext = context.clone()
            if (printedContext.token) {
                printedContext.token = "********"
            }
            println(printedContext)
        } else {
            if(context.release && context.overwrite) {
                context.client.deleteRelease(context.release.id)
                context.release = null
            } else if (context.release && context.allowUploadToExisting) {
                upload(context)
            }
            if(!context.release) {
                create(context)
                upload(context)
            }
        }
        
    }

    def create(def context) {
        context.release = context.client.createRelease(
            context.tagName,
            context.releaseName,
            context.targetCommitish,
            context.draft,
            context.prerelease,
            context.body
        )
    }

    def upload(def context) {
        Tika tika = new Tika()
        for (asset in context.assets.files) {
            String mimetype = tika.detect(asset)
            context.client.uploadAsset(context.release.upload_url, asset, mimetype)
        }
    }
}
