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

package org.apache.grails.intellij.plugin.fileType;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.fileTypes.PlainTextFileType;
import com.intellij.openapi.util.JDOMUtil;
import org.apache.grails.intellij.lib.testFramework.GrailsTestCase;
import org.apache.grails.intellij.lib.testFramework.UltimateOnlyTest;
import org.jdom.Element;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.experimental.categories.Category;

import java.net.URL;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GrailsViewFileTypeProviderTest extends GrailsTestCase {

  private static final String JSP_MODULE_DESCRIPTOR = "org.apache.grails.intellij.module.jsp.xml";

  public void testGspIsAViewFileTypeWithoutAnyProvider() {
    assertTrue(GrailsViewFileTypeProvider.isViewFileType(GspFileType.GSP_FILE_TYPE));
  }

  public void testUnrelatedFileTypesAreNotViews() {
    assertFalse(GrailsViewFileTypeProvider.isViewFileType(PlainTextFileType.INSTANCE));
  }

  /**
   * The jsp content module carries the JSP view file types and loads only where the
   * {@code com.intellij.jsp} plugin is loaded, as it is in the Ultimate test sandbox. An empty list
   * here means the module did not load - most likely because it is missing from the
   * {@code <content>} block of {@code plugin.xml}, which nothing else in the build checks.
   *
   * <p>Ultimate only since 2026.3: that release made the JSP plugin's
   * {@code intellij.javaee.jsp.shared} module a required one, and it depends on the Expression
   * Language plugin and {@code intellij.javaee.platform}, neither of which Community Edition
   * ships. The platform therefore refuses the whole JSP plugin there, and this module with it.
   */
  @Category(UltimateOnlyTest.class)
  public void testJspModuleContributesItsViewFileTypes() {
    List<GrailsViewFileTypeProvider> providers = GrailsViewFileTypeProvider.EP_NAME.getExtensionList();
    assertFalse("no provider registered: the jsp content module did not load", providers.isEmpty());

    for (GrailsViewFileTypeProvider provider : providers) {
      for (FileType fileType : provider.getViewFileTypes()) {
        assertTrue(fileType.getName(), GrailsViewFileTypeProvider.isViewFileType(fileType));
      }
    }
  }

  /**
   * A plugin-id dependency puts only that plugin's main module on a content module's class loader,
   * and the JSP plugin keeps its file types in a content module of its own
   * ({@code intellij.javaee.jsp.shared}), so the jsp descriptor has to name that module or
   * {@code getViewFileTypes()} ends in a {@code NoClassDefFoundError} in a running IDE. Nothing else
   * notices: this suite runs on a flat classpath, where the class resolves whatever the descriptor
   * says, and Plugin Verifier follows content-module dependencies on its own.
   *
   * <p>So this compares the two directly: the jar each view file type class is loaded from, which
   * is named after its module under {@code lib/modules}, against the modules the descriptor
   * declares. It also fails when a platform bump moves the file types to another module, which is
   * the moment the descriptor has to follow.
   */
  @Category(UltimateOnlyTest.class)
  public void testJspModuleDeclaresTheModulesItsViewFileTypesComeFrom() throws Exception {
    List<GrailsViewFileTypeProvider> providers = GrailsViewFileTypeProvider.EP_NAME.getExtensionList();
    assertFalse("no provider registered: the jsp content module did not load", providers.isEmpty());

    for (GrailsViewFileTypeProvider provider : providers) {
      Set<String> declared = declaredModuleDependencies(provider);
      for (FileType fileType : provider.getViewFileTypes()) {
        String module = contentModuleOf(fileType.getClass());
        if (module != null) {
          assertTrue(fileType.getClass().getName() + " is in content module " + module + ", which "
                     + JSP_MODULE_DESCRIPTOR + " does not declare (it declares " + declared + ")",
                     declared.contains(module));
        }
      }
    }
  }

  private static @NotNull Set<String> declaredModuleDependencies(@NotNull GrailsViewFileTypeProvider provider) throws Exception {
    URL descriptor = provider.getClass().getClassLoader().getResource(JSP_MODULE_DESCRIPTOR);
    assertNotNull(JSP_MODULE_DESCRIPTOR + " is not on the classpath of " + provider.getClass().getName(), descriptor);

    Set<String> modules = new HashSet<>();
    Element dependencies = JDOMUtil.load(descriptor).getChild("dependencies");
    if (dependencies != null) {
      for (Element module : dependencies.getChildren("module")) {
        modules.add(module.getAttributeValue("name"));
      }
    }
    return modules;
  }

  /**
   * The content module a class ships in, or {@code null} for a class of a plugin's main module.
   * JetBrains' plugins keep each content module in {@code lib/modules/<module name>.jar}.
   */
  private static @Nullable String contentModuleOf(@NotNull Class<?> aClass) {
    String resource = aClass.getName().replace('.', '/') + ".class";
    URL url = aClass.getClassLoader().getResource(resource);
    assertNotNull("cannot locate " + resource, url);

    String location = url.toExternalForm();
    int entry = location.indexOf("!/");
    assertTrue(aClass.getName() + " is not loaded from a jar: " + location, entry > 0);

    String jar = location.substring(0, entry);
    String marker = "/lib/modules/";
    int modules = jar.lastIndexOf(marker);
    if (modules < 0 || !jar.endsWith(".jar")) return null;
    return jar.substring(modules + marker.length(), jar.length() - ".jar".length());
  }
}
