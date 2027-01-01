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

package org.apache.grails.intellij.plugin.gradle;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.plugins.gradle.service.task.GradleTaskExecutionContext;
import org.jetbrains.plugins.gradle.settings.GradleExecutionSettings;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The init scripts the extension adds to a Gradle run of a Grails task. The settings carry them as
 * {@code --init-script <file>} arguments, so the test reads the scripts back from those files.
 */
public class GrailsTaskManagerExtensionTest extends BasePlatformTestCase {

  public void testNonGrailsTasksAreLeftAlone() {
    GradleExecutionSettings settings = settings("-Dfoo=bar", "build", "test");

    configure(settings);

    assertEmpty(settings.getArguments());
  }

  public void testGrailsTaskWithoutVmOptionsGetsNoScript() {
    GradleExecutionSettings settings = settings(null, "grails-run-app");

    configure(settings);

    assertEmpty(settings.getArguments());
  }

  public void testVmOptionsArePassedToTheGrailsTaskJvm() throws IOException {
    GradleExecutionSettings settings = settings("-Dfoo=bar -Xmx1g", "grails-run-app");

    configure(settings);

    List<String> scripts = initScripts(settings);
    assertSize(1, scripts);
    String script = scripts.get(0);
    assertTrue(script, script.contains("task.jvmOptions.jvmArgs = ['-Dfoo=bar' , '-Xmx1g' , *task.jvmOptions.jvmArgs]"));
    assertFalse("only test-app gets the test listener: " + script, script.contains("GrailsIdeaTestListener"));
  }

  public void testBackslashesInVmOptionsAreEscapedForTheGroovyScript() throws IOException {
    GradleExecutionSettings settings = settings("-Dhome=C:\\grails", "grails-run-app");

    configure(settings);

    String script = assertOneElement(initScripts(settings));
    assertTrue(script, script.contains("'-Dhome=C:\\\\grails'"));
  }

  public void testTestAppGetsTheTestListener() throws IOException {
    GradleExecutionSettings settings = settings(null, "grails-test-app");

    configure(settings);

    String script = assertOneElement(initScripts(settings));
    assertTrue(script, script.contains("task?.command.equals('test-app')"));
    assertTrue(script, script.contains(
      "-Dgrails.build.listeners=org.apache.grails.intellij.lib.grails.rt.GrailsIdeaTestListener"));
    assertTrue("the listener's jar is put on the task classpath: " + script,
               script.contains("task.runtimeClasspath += files(\""));
  }

  public void testTestAppWithVmOptionsGetsBothScripts() throws IOException {
    GradleExecutionSettings settings = settings("-Dfoo=bar", "grails-test-app");

    configure(settings);

    List<String> scripts = initScripts(settings);
    assertSize(2, scripts);
    assertTrue(scripts.get(0), scripts.get(0).contains("GrailsIdeaTestListener"));
    assertTrue(scripts.get(1), scripts.get(1).contains("task.jvmOptions.jvmArgs = ['-Dfoo=bar' , *task.jvmOptions.jvmArgs]"));
  }

  private static @NotNull GradleExecutionSettings settings(String vmOptions, String... tasks) {
    GradleExecutionSettings settings = new GradleExecutionSettings();
    settings.setTasks(Arrays.asList(tasks));
    settings.setJvmParameters(vmOptions);
    return settings;
  }

  private static void configure(@NotNull GradleExecutionSettings settings) {
    new GrailsTaskManagerExtension().configureTasks(settings, unusedContext());
  }

  /**
   * The extension decides from the settings alone, so the context is one that fails the test if
   * it is ever consulted; the interface is not meant to be implemented outside the platform.
   */
  private static @NotNull GradleTaskExecutionContext unusedContext() {
    return (GradleTaskExecutionContext)Proxy.newProxyInstance(
      GradleTaskExecutionContext.class.getClassLoader(),
      new Class<?>[]{GradleTaskExecutionContext.class},
      (proxy, method, args) -> {
        throw new AssertionError("the extension must not need the execution context: " + method.getName());
      });
  }

  private static @NotNull List<String> initScripts(@NotNull GradleExecutionSettings settings) throws IOException {
    List<String> arguments = settings.getArguments();
    List<String> scripts = new ArrayList<>();
    for (int i = 0; i < arguments.size(); i += 2) {
      assertEquals("every argument pair is an init script: " + arguments, "--init-script", arguments.get(i));
      scripts.add(Files.readString(Path.of(arguments.get(i + 1))));
    }
    return scripts;
  }
}
