pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*"); includeGroupByRegex("androidx\\..*"); includeGroup("com.google.testing.platform") } }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx\\..*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroup("com.google.ai.edge.litertlm")
            }
        }
        mavenCentral()
        // What runs code on the phone. Each file is pinned by its checksum in gradle/verification-metadata.xml.
        ivy("https://registry.npmjs.org") {
            patternLayout { artifact("[module]/-/[module]-[revision].[ext]") }
            metadataSources { artifact() }
            content { includeGroup("npm") }
        }
        ivy("https://cdn.jsdelivr.net/pyodide") {
            patternLayout { artifact("v[revision]/full/[module].[ext]") }
            metadataSources { artifact() }
            content { includeGroup("pyodide-library") }
        }
        // Python libraries that Pyodide does not have. They are pure Python, and their names begin with p.
        ivy("https://files.pythonhosted.org/packages/py3/p") {
            patternLayout { artifact("[module]/[module]-[revision]-py3-none-any.[ext]") }
            metadataSources { artifact() }
            content { includeGroup("pypi") }
        }
        // The source of the engine for GGUF files, as its makers released it.
        ivy("https://github.com/ggml-org") {
            patternLayout { artifact("[module]/archive/refs/tags/v[revision].[ext]") }
            metadataSources { artifact() }
            content { includeGroup("ggml-org") }
        }
    }
}
rootProject.name = "Alfa"
include(":app", ":phonemodel")
