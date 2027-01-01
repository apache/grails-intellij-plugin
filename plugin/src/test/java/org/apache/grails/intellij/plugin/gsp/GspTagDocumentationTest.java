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

package org.apache.grails.intellij.plugin.gsp;

import com.intellij.lang.documentation.ide.IdeDocumentationTargetProvider;
import com.intellij.platform.backend.documentation.DocumentationData;
import com.intellij.platform.backend.documentation.DocumentationTarget;
import com.intellij.platform.backend.documentation.impl.ImplKt;
import com.intellij.psi.PsiFile;
import org.apache.grails.intellij.lib.testFramework.GrailsTestCase;

import java.util.List;

public class GspTagDocumentationTest extends GrailsTestCase {
  @Override
  protected void setUp() throws Exception {
    super.setUp();

    // The attribute is not called "val": Groovy's lexer treats that as a keyword since 2026.3, and
    // the Groovy plugin resolves a named-argument label through its providers only when the label
    // is an identifier or a string, so testGroovyDoc would find no documentation for it.
    addTaglib("""
                class MyTagLib {
                  /**
                   * @attr value The doc text.
                   */
                  def xxx = {
                
                  }
                }
                """);
  }

  public void testGspDoc() {
    configureByView("a.gsp", "<g:xxx val<caret>ue='1'/>");

    assertEquals("The doc text.", getJavadoc());
  }

  public void testGroovyDoc() {
    configureByController("""
                            class CccController {
                              def foo = {
                                xxx(value<caret>: 1)
                              }
                            }
                            """);

    assertEquals("The doc text.", getJavadoc());
  }

  private String getJavadoc() {
    PsiFile file = myFixture.getFile();
    List<? extends DocumentationTarget> targets = IdeDocumentationTargetProvider.getInstance(getProject())
      .documentationTargets(myFixture.getEditor(), file, myFixture.getCaretOffset());
    assertOneElement(targets);

    DocumentationData data = ImplKt.computeDocumentationBlocking(targets.get(0).createPointer());
    return data == null ? null : data.getHtml();
  }
}
