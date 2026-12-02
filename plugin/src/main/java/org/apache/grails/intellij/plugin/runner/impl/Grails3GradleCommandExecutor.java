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

package org.apache.grails.intellij.plugin.runner.impl;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.JavaParameters;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.util.PathUtil;
import org.jetbrains.annotations.NotNull;
import org.apache.grails.intellij.lib.grails.rt.GrailsRtMarker;
import org.apache.grails.intellij.plugin.commands.Grails10CommandLines;
import org.apache.grails.intellij.plugin.runner.GrailsCommandLineExecutor;
import org.apache.grails.intellij.plugin.structure.Grails3Application;
import org.apache.grails.intellij.plugin.structure.GrailsApplication;
import org.apache.grails.intellij.plugin.mvc.MvcCommand;

import static org.apache.grails.intellij.plugin.runner.GrailsRunnerSetup.addPlainOutput;
import static org.apache.grails.intellij.plugin.runner.util.GrailsExecutionUtils.addCommonJvmOptions;

public final class Grails3GradleCommandExecutor extends GrailsCommandLineExecutor {

  /**
   * The Grails shell of Grails 3 to 9, which the Gradle import resolved. A project of Grails 10 has no shell, and
   * {@link Grails10CommandExecutor} runs its commands; only a build of Grails 10 from before its command line, whose
   * jar does not answer as that command line does, or for which the shell is chosen, runs them here
   * ({@link Grails10CommandLines}).
   */
  @Override
  public boolean isApplicable(@NotNull GrailsApplication grailsApplication) {
    return grailsApplication instanceof Grails3Application
           && !((Grails3Application)grailsApplication).getGradleData().getShellUrls().isEmpty()
           && Grails10CommandLines.runsShell(grailsApplication);
  }

  @Override
  public @NotNull JavaParameters createJavaParameters(@NotNull GrailsApplication grailsApplication, @NotNull MvcCommand command)
    throws ExecutionException {
    final JavaParameters params = new JavaParameters();
    params.setJdk(ProjectRootManager.getInstance(grailsApplication.getProject()).getProjectSdk());
    params.getVMParametersList().addAll("-XX:+TieredCompilation", "-XX:TieredStopAtLevel=1", "-XX:CICompilerCount=3");
    params.getVMParametersList().addParametersString(command.getVmOptions());
    addCommonJvmOptions(params);
    params.getClassPath().addAll(((Grails3Application)grailsApplication).getGradleData().getShellUrls());
    params.getClassPath().add(PathUtil.getJarPathForClass(GrailsRtMarker.class)); // we add rt.jar to enable execution of idea scripts
    params.setMainClass("org.grails.cli.GrailsCli");
    command.addToParametersList(params.getProgramParametersList());
    addPlainOutput(params.getProgramParametersList());
    params.setWorkingDirectory(VfsUtilCore.virtualToIoFile(grailsApplication.getRoot()));
    params.setDefaultCharset(grailsApplication.getProject());
    params.setUseClasspathJar(true);
    return params;
  }
}
