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
import com.intellij.openapi.projectRoots.Sdk;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.util.PathUtil;
import com.intellij.util.containers.ContainerUtil;
import org.jetbrains.annotations.NotNull;
import org.apache.grails.intellij.lib.grails.rt.GrailsRtMarker;
import org.apache.grails.intellij.plugin.GrailsBundle;
import org.apache.grails.intellij.plugin.runner.GrailsCommandLineExecutor;
import org.apache.grails.intellij.plugin.commands.Grails10CommandLines;
import org.apache.grails.intellij.plugin.runner.GrailsInstallationExecutor;
import org.apache.grails.intellij.plugin.sdk.GrailsSDK;
import org.apache.grails.intellij.plugin.sdk.GrailsSDKManager;
import org.apache.grails.intellij.plugin.structure.Grails3Application;
import org.apache.grails.intellij.plugin.structure.GrailsApplication;
import org.apache.grails.intellij.plugin.util.version.Version;
import org.apache.grails.intellij.plugin.mvc.MvcCommand;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.apache.grails.intellij.plugin.runner.GrailsRunnerSetup.addPlainOutput;
import static org.apache.grails.intellij.plugin.runner.util.GrailsExecutionUtils.addCommonJvmOptions;

public final class Grails3InstallationCommandExecutor extends GrailsCommandLineExecutor implements GrailsInstallationExecutor {

  /**
   * Not for a project of Grails 10, whose distribution has no Grails shell to start: {@link Grails10CommandExecutor}
   * runs its commands with the command line the Gradle import resolves. Only a build of Grails 10 from before that
   * command line, whose commands run in the shell ({@link Grails10CommandLines}), can run them in the one of a Grails
   * SDK.
   */
  @Override
  public boolean isApplicable(@NotNull GrailsApplication grailsApplication) {
    return grailsApplication instanceof Grails3Application
           && GrailsSDKManager.getGrailsSdk(grailsApplication) != null
           && Grails10CommandLines.runsShell(grailsApplication);
  }

  @Override
  public boolean isApplicable(@NotNull GrailsSDK grailsSdk) {
    return grailsSdk.getVersion().isAtLeast(Version.GRAILS_3_0);
  }

  @Override
  public @NotNull JavaParameters createJavaParameters(@NotNull GrailsApplication grailsApplication,
                                                      @NotNull MvcCommand command) throws ExecutionException {
    final GrailsSDK grailsSdk = GrailsSDKManager.getGrailsSdk(grailsApplication);
    if (grailsSdk == null) throw new ExecutionException(GrailsBundle.message("dialog.message.grails.sdk.not.defined"));

    final Sdk sdk = ProjectRootManager.getInstance(grailsApplication.getProject()).getProjectSdk();
    if (sdk == null) throw new ExecutionException(GrailsBundle.message("dialog.message.grails.sdk.not.defined"));

    final JavaParameters params = createJavaParameters(sdk, grailsSdk, command);
    params.setWorkingDirectory(VfsUtilCore.virtualToIoFile(grailsApplication.getRoot()));
    params.setDefaultCharset(grailsApplication.getProject());
    return params;
  }

  @Override
  public @NotNull JavaParameters createJavaParameters(@NotNull Sdk sdk, @NotNull GrailsSDK grailsSdk, @NotNull MvcCommand command)
    throws ExecutionException {
    final JavaParameters params = new JavaParameters();
    params.setJdk(sdk);
    params.getVMParametersList().addAll("-XX:+TieredCompilation", "-XX:TieredStopAtLevel=1", "-XX:CICompilerCount=3");
    params.getVMParametersList().addParametersString(command.getVmOptions());
    addCommonJvmOptions(params);
    params.getClassPath().addAllPaths(ContainerUtil.map(runClassPath(new File(grailsSdk.getPath())), File::toPath));
    params.getClassPath().add(PathUtil.getJarPathForClass(GrailsRtMarker.class)); // we add rt.jar to enable execution of idea scripts
    params.setMainClass("org.grails.cli.GrailsCli");
    command.addToParametersList(params.getProgramParametersList());
    if (!grailsSdk.getVersion().isAtLeast(Version.GRAILS_4_0)) {
      addPlainOutput(params.getProgramParametersList());
    }
    params.setUseClasspathJar(true);
    return params;
  }

  private static List<File> runClassPath(File grailsSDKHome) {
    final File grailsSDKDist = new File(grailsSDKHome.getAbsolutePath() + "/dist");
    final File grailsSDKLib = new File(grailsSDKHome.getAbsolutePath() + "/lib");
    if (!grailsSDKDist.exists() || !grailsSDKLib.exists()) return Collections.emptyList();
    final List<File> result = new ArrayList<>();
    FileUtil.processFilesRecursively(grailsSDKHome, file -> {
      final String fileName = file.getName();
      if (fileName.endsWith(".jar") &&
          !fileName.endsWith("-sources.jar") &&
          !fileName.endsWith("-javadoc.jar") &&
          !fileName.matches("javaee-(web-)?api(-\\d(\\.\\d)*)?.jar")) {
        result.add(file);
      }
      return true;
    });
    return result;
  }
}
