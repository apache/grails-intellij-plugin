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

import com.intellij.ide.starters.remote.SERVER_APPLICATION_TYPES
import com.intellij.ide.starters.remote.SERVER_LANGUAGE_LEVELS_KEY
import com.intellij.ide.starters.remote.SERVER_LANGUAGE_LEVEL_KEY
import com.intellij.ide.starters.remote.WebStarterContext
import com.intellij.ide.starters.shared.LibraryLinkType
import com.intellij.ide.starters.shared.StarterAppType
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.io.IOException

/**
 * The wizard's reading of the Grails Forge documents, fed from canned JSON instead of a server.
 * The documents are parsed with the Jackson 3 mapper, the same node type the platform's
 * `loadJsonData` hands the builder.
 */
class GrailsForgeModuleBuilderTest : BasePlatformTestCase() {

  private val mapper = JsonMapper.builder().build()

  private val selectOptions = """
    {
      "type": {"options": [
        {"name": "WEB", "title": "Web Application"},
        {"name": "REST_API", "title": "Rest API"}
      ]},
      "jdkVersion": {
        "options": [
          {"name": "JDK_17", "label": "17"},
          {"name": "JDK_21", "label": "21"}
        ],
        "defaultOption": {"name": "JDK_21"}
      }
    }
  """

  private val webFeatures = """
    {"features": [
      {"name": "asset-pipeline", "title": "Asset Pipeline", "category": "View",
       "description": "Adds the asset pipeline (https://github.com/wondrify/asset-pipeline)"},
      {"name": "gsp", "title": "GSP", "category": "View", "description": "Adds GSP views"},
      {"name": "mongodb", "title": "MongoDB", "category": "Database", "description": "Adds GORM for MongoDB"}
    ]}
  """

  private val restFeatures = """
    {"features": [
      {"name": "views-json", "title": "JSON Views", "category": "View", "description": "Adds JSON views"}
    ]}
  """

  private val versions = """{"versions": {"grails.version": "7.1.0"}}"""

  private fun documents(options: String = selectOptions, versionsJson: String = versions): Map<String, String> = mapOf(
    "https://forge.example/select-options" to options,
    "https://forge.example/application-types/WEB/features" to webFeatures,
    "https://forge.example/application-types/REST_API/features" to restFeatures,
    "https://forge.example/versions" to versionsJson
  )

  private fun loader(documents: Map<String, String>, requested: MutableList<String> = mutableListOf()): (String) -> JsonNode = { url ->
    requested.add(url)
    mapper.readTree(documents[url] ?: throw IOException("unexpected request: $url"))
  }

  fun testReadsApplicationTypesVersionAndLanguageLevels() {
    val requested = mutableListOf<String>()
    // The trailing slash must not double up in the document URLs.
    val options = GrailsForgeModuleBuilder().readServerOptions("https://forge.example/", loader(documents(), requested))

    assertEquals(listOf("https://forge.example/select-options",
                        "https://forge.example/application-types/WEB/features",
                        "https://forge.example/application-types/REST_API/features",
                        "https://forge.example/versions"), requested)

    assertEquals(listOf("WEB" to "Web Application", "REST_API" to "Rest API"),
                 options.getUserData(SERVER_APPLICATION_TYPES)!!.map { it.id to it.title })

    val version = options.frameworkVersions.single()
    assertEquals("7.1.0", version.id)
    assertEquals("7.1.0", version.title)
    assertTrue(version.isDefault)

    val levels = options.getUserData(SERVER_LANGUAGE_LEVELS_KEY)!!
    assertEquals(listOf(Triple("JDK_17", "17", "17"), Triple("JDK_21", "21", "21")),
                 levels.map { Triple(it.id, it.title, it.javaVersion) })
    assertEquals("JDK_21", options.getUserData(SERVER_LANGUAGE_LEVEL_KEY)!!.id)
  }

  fun testGroupsFeaturesByCategoryPerApplicationType() {
    val options = GrailsForgeModuleBuilder().readServerOptions("https://forge.example", loader(documents()))

    val categories = options.dependencyCategories
    assertEquals(listOf("View", "Database", "View"), categories.map { it.title })

    val webView = categories[0]
    assertEquals(listOf("asset-pipeline", "gsp"), webView.dependencies.map { it.id })
    assertEquals(listOf("mongodb"), categories[1].dependencies.map { it.id })
    assertEquals(listOf("views-json"), categories[2].dependencies.map { it.id })

    // A category belongs to the application type whose feature list it came from.
    assertTrue(webView.isAvailable(contextFor("WEB")))
    assertFalse(webView.isAvailable(contextFor("REST_API")))
    assertTrue(categories[2].isAvailable(contextFor("REST_API")))
  }

  fun testMovesATrailingLinkOutOfTheDescription() {
    val options = GrailsForgeModuleBuilder().readServerOptions("https://forge.example", loader(documents()))
    val features = options.dependencyCategories[0].dependencies

    val assetPipeline = features[0]
    assertEquals("Asset Pipeline", assetPipeline.title)
    assertEquals("Adds the asset pipeline", assetPipeline.description)
    val link = assetPipeline.links.single()
    assertEquals(LibraryLinkType.WEBSITE, link.type)
    assertEquals("https://github.com/wondrify/asset-pipeline", link.url)

    val gsp = features[1]
    assertEquals("Adds GSP views", gsp.description)
    assertTrue(gsp.links.isEmpty())
  }

  fun testLanguageLevelsAreOptional() {
    val withoutJdks = """{"type": {"options": [{"name": "WEB", "title": "Web Application"}]}}"""
    val options = GrailsForgeModuleBuilder().readServerOptions("https://forge.example", loader(documents(options = withoutJdks)))

    assertNull(options.getUserData(SERVER_LANGUAGE_LEVELS_KEY))
    assertNull(options.getUserData(SERVER_LANGUAGE_LEVEL_KEY))
    assertEquals(listOf("WEB"), options.getUserData(SERVER_APPLICATION_TYPES)!!.map { it.id })
  }

  fun testMissingApplicationTypesIsAnError() {
    assertEquals("Unable to read application types", readFailure(documents(options = "{}")))
  }

  fun testMissingGrailsVersionIsAnError() {
    assertEquals("Unable to read Grails version", readFailure(documents(versionsJson = """{"versions": {}}""")))
  }

  private fun readFailure(documents: Map<String, String>): String? {
    try {
      GrailsForgeModuleBuilder().readServerOptions("https://forge.example", loader(documents))
    }
    catch (e: IOException) {
      return e.message
    }
    fail("the documents should not have been readable")
    return null
  }

  private fun contextFor(applicationTypeId: String): WebStarterContext {
    val context = WebStarterContext()
    context.applicationType = StarterAppType(applicationTypeId, applicationTypeId)
    return context
  }
}
