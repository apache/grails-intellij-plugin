/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.apache.grails.intellij.plugin.feature.forge

import com.intellij.ide.starters.local.StarterModuleBuilder
import com.intellij.ide.starters.remote.SERVER_APPLICATION_TYPES
import com.intellij.ide.starters.remote.SERVER_LANGUAGE_LEVELS_KEY
import com.intellij.ide.starters.remote.SERVER_LANGUAGE_LEVEL_KEY
import com.intellij.ide.starters.remote.WebStarterContext
import com.intellij.ide.starters.remote.WebStarterContextProvider
import com.intellij.ide.starters.remote.WebStarterDependency
import com.intellij.ide.starters.remote.WebStarterDependencyCategory
import com.intellij.ide.starters.remote.WebStarterFrameworkVersion
import com.intellij.ide.starters.remote.WebStarterModuleBuilder
import com.intellij.ide.starters.remote.WebStarterServerOptions
import com.intellij.ide.starters.remote.unzipSubfolder
import com.intellij.ide.starters.remote.wizard.WebStarterInitialStep
import com.intellij.ide.starters.shared.LibraryLink
import com.intellij.ide.starters.shared.LibraryLinkType
import com.intellij.ide.starters.shared.StarterAppType
import com.intellij.ide.starters.shared.StarterLanguage
import com.intellij.ide.starters.shared.StarterLanguageLevel
import com.intellij.ide.starters.shared.StarterProjectType
import com.intellij.ide.starters.shared.StarterTestRunner
import com.intellij.openapi.observable.properties.GraphProperty
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.io.FileUtil
import com.intellij.ui.dsl.builder.BottomGap
import com.intellij.ui.dsl.builder.Panel
import com.intellij.util.Url
import com.intellij.util.Urls
import org.apache.grails.intellij.plugin.GrailsBundle
import org.apache.grails.intellij.plugin.GroovyMvcIcons
import tools.jackson.databind.JsonNode
import java.io.File
import java.io.IOException
import java.util.function.Supplier
import java.util.regex.Pattern
import javax.swing.Icon

internal class GrailsForgeModuleBuilder : WebStarterModuleBuilder() {
  private val SERVLET_KEY: Key<ServletType> = Key.create("grails.servlet.type")
  private val GORM_KEY: Key<GormType> = Key.create("grails.gorm.type")

  private val INVALID_ARTIFACT_SYMBOL_PATTERN: Regex = Regex("[^a-zA-Z0-9_.-]")

  override fun getDefaultServerUrl(): String = "https://latest.grails.org"

  override fun getBuilderId(): String = "grails-6"
  override fun getNodeIcon(): Icon = GroovyMvcIcons.Grails
  @Suppress("HardCodedStringLiteral")
  override fun getPresentableName(): String = "Grails"
  @Suppress("HardCodedStringLiteral")
  override fun getDescription(): String = "Grails"
  override fun isShowProjectTypes(): Boolean = false
  override fun isReformatAfterCreation(project: Project): Boolean = false

  override fun getProjectTypes(): List<StarterProjectType> {
    return listOf(StarterProjectType("GRADLE", "Gradle"))
  }

  override fun getLanguages(): List<StarterLanguage> {
    return listOf(StarterLanguage("GROOVY", "Groovy", "Groovy"))
  }

  override fun getTestFrameworks(): List<StarterTestRunner> {
    return listOf(
      StarterTestRunner("SPOCK", "Spock"),
      StarterTestRunner("JUNIT", "JUnit")
    )
  }

  override fun getApplicationTypes(): List<StarterAppType> {
    return listOf(
      StarterAppType("WEB", "Web Application"),
      StarterAppType("REST-API", "Rest API"),
      StarterAppType("WEB_PLUGIN", "Web Plugin"),
      StarterAppType("PLUGIN", "Plugin")
    )
  }

  override fun getDefaultLanguageLevel(): StarterLanguageLevel = StarterLanguageLevel("JDK_11", "11", "11")

  override fun getLanguageLevels(): List<StarterLanguageLevel> {
    return listOf(
      StarterLanguageLevel("JDK_17", "17", "17"),
      StarterLanguageLevel("JDK_11", "11", "11")
    )
  }

  override fun getFilePathsToOpen(): List<String> = listOf("README.md")

  override fun loadServerOptions(serverUrl: String): WebStarterServerOptions {
    return readServerOptions(serverUrl) { url -> loadJsonData(url) }
  }

  /**
   * Builds the wizard's options from the three Grails Forge documents (`select-options`, one
   * `features` list per application type, and `versions`), each fetched through [loadJson]. The
   * loader is a parameter so the reading can be exercised without a server; the wizard passes the
   * platform's [loadJsonData], which is why the nodes are Jackson 3 ones.
   */
  internal fun readServerOptions(serverUrl: String, loadJson: (String) -> JsonNode): WebStarterServerOptions {
    val baseUrl = serverUrl.removeSuffix("/")
    val optionsJson = loadJson("$baseUrl/select-options")
    val typesNode = optionsJson.get("type")?.get("options") ?: throw IOException("Unable to read application types")

    // values(), not map: Jackson 3 gives JsonNode a map(Function) member that would win over
    // Kotlin's Iterable.map and apply the lambda to the array node itself.
    val types = typesNode.values().map { typeObject ->
      val id = typeObject.get("name").asString()
      val title = typeObject.get("title").asString()
      StarterAppType(id, title)
    }

    val descriptionLinkPattern = Pattern.compile(" \\((http[s]?://[^\\s]+)\\)")
    val dependencyCategories = types.flatMap {
      readFeatures(it.id, loadJson("$baseUrl/application-types/${it.id}/features"), descriptionLinkPattern)
    }

    val versionsJson = loadJson("$baseUrl/versions")
    val version = versionsJson.get("versions")?.get("grails.version")?.asString()
                  ?: throw IOException("Unable to read Grails version")

    val options = WebStarterServerOptions(listOf(WebStarterFrameworkVersion(version, version, true)), dependencyCategories)
    options.putUserData(SERVER_APPLICATION_TYPES, types)

    val jdkConfigObject = optionsJson.get("jdkVersion")
    val jdkNodes = jdkConfigObject?.get("options")
    if (jdkNodes != null) {
      val languageLevels = jdkNodes.values().map { jdkObject ->
        val id = jdkObject.get("name").asString()
        val title = jdkObject.get("label").asString()
        StarterLanguageLevel(id, title, id.removePrefix("JDK_"))
      }
      options.putUserData(SERVER_LANGUAGE_LEVELS_KEY, languageLevels)

      val defaultOptionName = jdkConfigObject.get("defaultOption")?.get("name")?.asString()
      if (defaultOptionName != null) {
        val defaultLanguageLevel = languageLevels.find { it.id == defaultOptionName }
        options.putUserData(SERVER_LANGUAGE_LEVEL_KEY, defaultLanguageLevel)
      }
    }

    return options
  }

  private fun readFeatures(appTypeId: String,
                           featuresRoot: JsonNode,
                           descriptionLinkPattern: Pattern): Collection<WebStarterDependencyCategory> {
    val categories = mutableMapOf<String, GrailsFeatureCategory>()

    for (featureElement in featuresRoot.get("features")) {
      val categoryName = featureElement.get("category").asString()
      val category = categories.getOrPut(categoryName) {
        GrailsFeatureCategory(appTypeId, categoryName)
      }

      val id = featureElement.get("name").asString()
      val title = featureElement.get("title").asString()
      var description = featureElement.get("description").asString()

      val matcher = descriptionLinkPattern.matcher(description)
      val links: List<LibraryLink> = if (matcher.find()) {
        description = description.substring(0, matcher.start()) + description.substring(matcher.end())
        listOf(LibraryLink(LibraryLinkType.WEBSITE, matcher.group(1)))
      }
      else {
        emptyList()
      }

      category.features.add(WebStarterDependency(id, title, description, links))
    }

    return categories.values
  }

  override fun composeGeneratorUrl(serverUrl: String, starterContext: WebStarterContext): Url {
    return composeEndpointUrl(starterContext, serverUrl)
  }

  private fun composeEndpointUrl(starterContext: WebStarterContext, serverUrl: String): Url {
    val basePackage = suggestBasePackage(starterContext.group, starterContext.artifact)
    var url = Urls.newFromEncoded(serverUrl.removeSuffix("/") + "/create/" + starterContext.applicationType!!.id + "/" + basePackage)

    val servletType = getServletType()
    val gormType = getGormType()

    url = url.addParameters(mapOf(
      "test" to starterContext.testFramework!!.id,
      "javaVersion" to starterContext.languageLevel!!.id,
      "servlet" to servletType.id,
      "gorm" to gormType.id
    ))

    if (starterContext.dependencies.isNotEmpty()) {
      val features = starterContext.dependencies.joinToString(",") { it.id }
      url = url.addParameters(mapOf("features" to features))
    }

    return url
  }

  private fun suggestBasePackage(group: String, artifact: String): String {
    val groupPrefix = group.lowercase().split(".")
      .joinToString(".") { StarterModuleBuilder.sanitizePackage(it) }

    return "$groupPrefix.${sanitizeArtifact(artifact)}"
  }

  private fun sanitizeArtifact(input: String): String {
    val fileName = FileUtil.sanitizeFileName(input, false)
    return fileName
      .replace(INVALID_ARTIFACT_SYMBOL_PATTERN, "_")
      .lowercase()
  }

  override fun extractGeneratorResult(tempZipFile: File, contentEntryDir: File) {
    unzipSubfolder(tempZipFile, contentEntryDir)
  }

  private fun setServletType(servletType: ServletType) {
    starterContext.putUserData(SERVLET_KEY, servletType)
  }

  private fun getServletType(): ServletType {
    return starterContext.getUserData(SERVLET_KEY) ?: ServletType.TOMCAT
  }

  private fun setGormType(gormType: GormType) {
    starterContext.putUserData(GORM_KEY, gormType)
  }

  private fun getGormType(): GormType {
    return starterContext.getUserData(GORM_KEY) ?: GormType.HIBERNATE
  }

  override fun createOptionsStep(contextProvider: WebStarterContextProvider): WebStarterInitialStep {
    return object : WebStarterInitialStep(contextProvider) {
      private val servletProperty: GraphProperty<ServletType> = propertyGraph.property(ServletType.TOMCAT)
      private val gormProperty: GraphProperty<GormType> = propertyGraph.property(GormType.HIBERNATE)

      override fun addFieldsAfter(layout: Panel) {
        layout.row(GrailsBundle.message("module.builder.servlet.type")) {
          segmentedButton(ServletType.entries.toList()) { text = it.messagePointer.get() }
            .bind(servletProperty)
        }.bottomGap(BottomGap.SMALL)

        setServletType(servletProperty.get())
        servletProperty.afterChange { setServletType(it) }

        layout.row(GrailsBundle.message("module.builder.gorm.type")) {
          segmentedButton(GormType.entries.toList()) { text = it.message }
            .bind(gormProperty)
        }.bottomGap(BottomGap.SMALL)

        setGormType(GormType.HIBERNATE)
        gormProperty.afterChange { pluginType ->
          setGormType(pluginType)
        }
      }
    }
  }

  private class GrailsFeatureCategory(
    private val appTypeId: String,
    title: String,
    val features: MutableList<WebStarterDependency> = mutableListOf()
  ) : WebStarterDependencyCategory(title, features) {
    override fun isAvailable(starterContext: WebStarterContext): Boolean {
      return starterContext.applicationType?.id == appTypeId
    }
  }

  private enum class ServletType(
    val id: String,
    val messagePointer: Supplier<String>
  ) {
    NONE("NONE", GrailsBundle.messagePointer("module.builder.servlet.type.none")),
    TOMCAT("TOMCAT", GrailsBundle.messagePointer("module.builder.servlet.type.tomcat")),
    JETTY("JETTY", GrailsBundle.messagePointer("module.builder.servlet.type.jetty")),
    UNDERTOW("UNDERTOW", GrailsBundle.messagePointer("module.builder.servlet.type.undertow"))
  }

  private enum class GormType(
    val id: String,
    val message: String
  ) {
    HIBERNATE("HIBERNATE", "Hibernate"),
    MONGODB("MONGODB", "MongoDB"),
    NEO4J("NEO4J", "Neo4j")
  }
}
