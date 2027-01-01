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

import com.intellij.openapi.externalSystem.model.Key;
import com.intellij.openapi.externalSystem.model.ProjectKeys;
import com.intellij.openapi.externalSystem.model.ProjectSystemId;
import com.intellij.openapi.externalSystem.model.project.AbstractExternalEntityData;
import com.intellij.serialization.PropertyMapping;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

public final class GrailsModuleData extends AbstractExternalEntityData {
  public static final @NotNull Key<GrailsModuleData> KEY =
    Key.create(GrailsModuleData.class, ProjectKeys.LIBRARY_DEPENDENCY.getProcessingWeight() + 1);

  private final @NotNull String grailsVersion;

  private final @NotNull String grailsPluginId;

  private final @Nullable List<String> shellUrls;

  private final @Nullable List<String> commandLineUrls;

  public GrailsModuleData(@NotNull ProjectSystemId owner,
                          @NotNull String grailsVersion,
                          @NotNull String grailsPluginId,
                          @Nullable List<String> shellUrls) {
    this(owner, grailsVersion, grailsPluginId, shellUrls, null);
  }

  @PropertyMapping({"owner", "grailsVersion", "grailsPluginId", "shellUrls", "commandLineUrls"})
  public GrailsModuleData(@NotNull ProjectSystemId owner,
                          @NotNull String grailsVersion,
                          @NotNull String grailsPluginId,
                          @Nullable List<String> shellUrls,
                          @Nullable List<String> commandLineUrls) {
    super(owner);
    this.grailsVersion = grailsVersion;
    this.grailsPluginId = grailsPluginId;
    this.shellUrls = shellUrls;
    this.commandLineUrls = commandLineUrls;
  }

  public @NotNull String getGrailsVersion() {
    return grailsVersion;
  }

  public @NotNull String getGrailsPluginId() {
    return grailsPluginId;
  }

  /**
   * @return the class path of the Grails shell of the project's version; empty when the import could not resolve it,
   * which for a project of Grails 10 and later is the rule, since only the builds of Grails 10 from before its command
   * line have the shell
   */
  public @NotNull List<String> getShellUrls() {
    return shellUrls == null ? Collections.emptyList() : shellUrls;
  }

  /**
   * @return for a project of Grails 10 and later, the jar of its command line, the {@code all} jar of
   * {@code org.apache.grails:grails-cli}; empty for an earlier version, when the import could not resolve it, and for
   * a project imported before the plugin resolved it
   */
  public @NotNull List<String> getCommandLineUrls() {
    return commandLineUrls == null ? Collections.emptyList() : commandLineUrls;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;
    if (!super.equals(o)) return false;

    GrailsModuleData data = (GrailsModuleData)o;

    if (!grailsVersion.equals(data.grailsVersion)) return false;
    if (!grailsPluginId.equals(data.grailsPluginId)) return false;
    if (shellUrls != null ? !shellUrls.equals(data.shellUrls) : data.shellUrls != null) return false;
    if (commandLineUrls != null ? !commandLineUrls.equals(data.commandLineUrls) : data.commandLineUrls != null) return false;

    return true;
  }

  @Override
  public int hashCode() {
    int result = super.hashCode();
    result = 31 * result + grailsVersion.hashCode();
    result = 31 * result + grailsPluginId.hashCode();
    result = 31 * result + (shellUrls != null ? shellUrls.hashCode() : 0);
    result = 31 * result + (commandLineUrls != null ? commandLineUrls.hashCode() : 0);
    return result;
  }
}
