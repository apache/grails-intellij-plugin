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

package org.apache.grails.intellij.plugin.config;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.projectRoots.JavaSdk;
import com.intellij.openapi.projectRoots.Sdk;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.ui.ComboBox;
import com.intellij.testFramework.IdeaTestUtil;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextArea;
import com.intellij.util.ThrowableRunnable;
import com.intellij.util.messages.MessageBusConnection;
import org.apache.grails.intellij.lib.testFramework.GrailsTestCase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;


/**
 * The settings page as the platform drives it: built once, reset from the services, edited through
 * its folder lists and spinner, applied back to them, and disposed. The lists and the preview are
 * reached through the built component because they are private fields, and the page is only ever
 * used through the {@code Configurable} API.
 */
public class GrailsCustomFoldersConfigurableUiTest extends GrailsTestCase {

  // The page is Swing, which the minimal Mock JDK 11 does not ship.
  @Override
  protected @NotNull Supplier<Sdk> getTestJdk() {
    return () -> JavaSdk.getInstance().createJdk("TEST_JDK", IdeaTestUtil.requireRealJdkHome(), false);
  }

  /** FR23: the panel is built once and reused, so the settings dialog never loses a user's edits. */
  public void testCreateComponentBuildsOnePanel() {
    GrailsCustomFoldersConfigurable configurable = page();

    JComponent first = configurable.createComponent();
    assertNotNull(first);
    assertSame("the built panel is cached and handed back on the second call",
               first, configurable.createComponent());
  }

  /** FR25: {@code reset()} seeds both row lists and the spinner from the services. */
  public void testResetSeedsBothRowListsAndTheSpinnerFromTheServices() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(List.of("global/a", "global/b"));
      projectService().setFolders(List.of("project/c"));
      appService().setMaxFolders(10);

      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      assertEquals(List.of("global/a", "global/b"), globalRows(configurable).getRows());
      assertEquals(List.of("project/c"), projectRows(configurable).getRows());
      assertEquals("the spinner is seeded from the persisted setting, not from a constant",
                   10, spinnerValue(configurable));
      assertFalse("nothing is edited yet, so the page is not modified", configurable.isModified());
    });
  }

  /**
   * FR22: the page's description states the cap the user is editing, so the text is right whether
   * the setting is the default of six or anything else.
   */
  public void testDescriptionCarriesTheCapBeingEdited() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setMaxFolders(10);
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();

      assertTrue(descriptionText(configurable).contains("at most 10 folders in total"));
      assertFalse("the description no longer claims a compiled-in cap",
                  descriptionText(configurable).contains("at most 3"));
    });
  }

  /**
   * A row edit or a spinner edit is what {@code isModified()} must see: the page is offered as
   * modified exactly when the services hold something other than what is on screen.
   */
  public void testIsModifiedFollowsTheRowsAndTheSpinner() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(List.of("global/a"));
      projectService().setFolders(List.of("project/c"));
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();
      assertFalse("a freshly reset page differs from nothing", configurable.isModified());

      globalRows(configurable).addRow("global/edited");
      assertTrue("an appended row makes the page modified", configurable.isModified());

      configurable.reset();
      assertFalse("reset() brings the page back in line with the services", configurable.isModified());

      spinner(configurable).setValue(9);
      assertTrue("a spinner edit alone also makes the page modified", configurable.isModified());
    });
  }

  /** FR32: no row is dropped for being over the cap, and both lists plus the cap are persisted. */
  public void testApplyWritesBothServicesAndTheSpinner() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow("global/one");
      globalRows(configurable).addRow("global/two");
      projectRows(configurable).addRow("project/three");
      spinner(configurable).setValue(12);

      configurable.apply();

      assertEquals(List.of("global/one", "global/two"), appService().getFolders());
      assertEquals(List.of("project/three"), projectService().getFolders());
      assertEquals(12, appService().getMaxFolders());
      assertFalse("the page now matches what was written", configurable.isModified());
    });
  }

  /**
   * Two spellings of one folder in a list are one folder once stored, and the page has to know that:
   * comparing the raw rows against the store leaves the page modified forever after such an Apply,
   * which reads as an edit that was not saved.
   */
  public void testApplyOfARowListWithADuplicateLeavesThePageUnmodified() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow("global/one");
      globalRows(configurable).addRow("global/one/");
      assertTrue("a duplicate spelling is a change worth applying", configurable.isModified());

      configurable.apply();

      assertEquals("the duplicate is stored once", List.of("global/one"), appService().getFolders());
      assertFalse("the page now matches what was written, duplicate and all",
                  configurable.isModified());
    });
  }

  /** One Apply must cost one pane rebuild per open project, not one per field written. */
  public void testApplyPublishesOneGlobalChange() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      int[] published = {0};
      MessageBusConnection connection = ApplicationManager.getApplication().getMessageBus()
        .connect(getTestRootDisposable());
      connection.subscribe(GrailsCustomFoldersAppService.GlobalFoldersChangedListener.TOPIC,
                          () -> published[0]++);
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow("global/one");
      spinner(configurable).setValue(12);
      configurable.apply();

      assertEquals("the folder list and the cap are written in a single publish", 1, published[0]);
    });
  }

  /**
   * FR17: a path the Grails view could not use — one that names a file — is refused, naming its area
   * and row, and nothing is written.
   */
  public void testApplyRejectsAPathNamingAFileNamingTheAreaAndTheRow() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(List.of("global/stored"));
      projectService().setFolders(Collections.<String>emptyList());
      myFixture.addFileToProject("README.md", "# readme");
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      projectRows(configurable).addRow("docs");
      projectRows(configurable).addRow("README.md");

      try {
        configurable.apply();
        fail("a file cannot be shown as a folder");
      }
      catch (ConfigurationException e) {
        String message = String.valueOf(e.getMessage());
        assertTrue("the message names the area: " + message,
                   message.contains("This project's folders"));
        assertTrue("the message names the row: " + message, message.contains("row 2"));
        assertTrue("the message quotes the path: " + message, message.contains("README.md"));
        assertTrue("the message says what is wrong: " + message, message.contains("is a file, not a folder"));

        assertEquals("nothing of the global defaults is written either",
                     List.of("global/stored"), appService().getFolders());
        assertEquals("nor is anything this project owned",
                     Collections.<String>emptyList(), projectService().getFolders());
      }
    });
  }

  /**
   * FR17: the row the message names has to be the one the user sees. A list holding an unused blank
   * row is numbered over the rows as displayed, so an invalid path in the third row is "row 3"
   * even though it is the second row that holds a path — otherwise the message points at the wrong
   * row and Apply reports the same wrong number again.
   */
  public void testApplyNumbersTheRowTheUserSees() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      myFixture.addFileToProject("README.md", "# readme");
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      projectRows(configurable).addRow("");
      projectRows(configurable).addRow("docs");
      projectRows(configurable).addRow("README.md");

      try {
        configurable.apply();
        fail("a path that names a file is refused");
      }
      catch (ConfigurationException e) {
        String message = String.valueOf(e.getMessage());
        assertTrue("the message names the row beside the offending path: " + message,
                   message.contains("row 3"));
        assertEquals("the rows before the offending one are not written either",
                     Collections.<String>emptyList(), projectService().getFolders());
      }
    });
  }

  /**
   * Paths outside the application root are what the custom folders are for: an absolute path, one
   * starting with {@code ~} and one climbing out with {@code ..} are all stored as typed.
   */
  public void testApplyAcceptsPathsOutsideTheApplicationRoot() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      String outside = OutsideProjectDirectory.create(getTestRootDisposable(), "ui-outside").getPath();
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      projectRows(configurable).addRow(outside);
      projectRows(configurable).addRow("../shared/docs");
      globalRows(configurable).addRow("~/notes");

      configurable.apply();

      assertEquals(List.of(outside, "../shared/docs"), projectService().getFolders());
      assertEquals(List.of("~/notes"), appService().getFolders());
    });
  }

  /**
   * The settings dialog asks {@code isModified()} after every key press. While a row is being
   * edited that must read as modified without committing the edit — committing would stop editing
   * and steal the keystrokes still being typed.
   */
  public void testIsModifiedWhileARowIsBeingEditedKeepsTheEditOpen() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      GrailsCustomFoldersList rows = projectRows(configurable);
      rows.addTypedPath();
      editorOf(rows).setText("build");

      assertTrue("an edit in progress is a change worth applying", configurable.isModified());
      assertTrue("isModified() must not commit the edit", rows.isEditing(0));
      assertEquals("and the typed text stays in the editor", "build", editorOf(rows).getText());
    });
  }

  /**
   * Committing a row edit on the page itself: the cell-updated event reaches the preview, which
   * reads both lists while the table still reports editing. That read must not re-enter the
   * commit (the stack overflow this page shipped with), and the preview shows the committed row.
   */
  public void testCommittingAProjectRowEditUpdatesThePreview() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();
      assertEquals("nothing is configured yet", "", previewText(configurable));

      GrailsCustomFoldersList rows = projectRows(configurable);
      rows.addTypedPath();
      editorOf(rows).setText("build");
      rows.stopEditing();

      assertFalse("the commit closes the editor", rows.isEditing(0));
      assertEquals("the committed row reaches the preview", "build", previewText(configurable));
      assertTrue("and the page reads as modified", configurable.isModified());
    });
  }

  /**
   * The project rows are validated against this project's application root, which the light
   * fixture registers: a path resolving inside it survives {@code apply()}. The other branch of
   * that lookup — no application in the project — cannot be built by a light fixture, because
   * {@code GrailsTestCase.setUp} always registers one, so only the configured case is asserted.
   */
  public void testApplyAcceptsAPathInsideTheApplicationRoot() throws ConfigurationException {
    withGlobalDefaults(() -> {
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      projectRows(configurable).addRow("grails-app/domain");

      configurable.apply();

      assertEquals(List.of("grails-app/domain"), projectService().getFolders());
    });
  }

  /**
   * FR17: an absolute global default names the same thing in every project, so one that names a file
   * is refused like a project folder.
   */
  public void testApplyRejectsAnAbsoluteGlobalPathNamingAFile() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      String file = OutsideProjectDirectory.create(getTestRootDisposable(), "ui-global-file", "notes.md")
                      .getPath() + "/notes.md";
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow(file);

      try {
        configurable.apply();
        fail("a file is refused for the global defaults too");
      }
      catch (ConfigurationException e) {
        String message = String.valueOf(e.getMessage());
        assertTrue("the message names the area: " + message, message.contains("Global defaults"));
        assertTrue("the message names the row: " + message, message.contains("row 1"));
      }
    });
  }

  /**
   * A relative global default is read against each project's own root, so naming a file in this
   * project says nothing about the others: it is not refused here.
   */
  public void testApplyAcceptsARelativeGlobalPathThatNamesAFileInThisProject() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      myFixture.addFileToProject("README.md", "# readme");
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow("README.md");
      configurable.apply();

      assertEquals(List.of("README.md"), appService().getFolders());
    });
  }

  /**
   * FR33: the preview and the source indicator read the rows and the spinner as they are edited.
   * The page is only reset from the stored services once, so everything after that is live.
   */
  public void testPreviewAndSourceIndicatorTrackTheRowsAndTheCap() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      globalRows(configurable).addRow("global/a");
      projectRows(configurable).addRow("project/b");

      assertEquals("this project's folders come first, then the global defaults",
                   "project/b\nglobal/a", previewText(configurable));
      assertEquals("using this project's folders plus global defaults",
                   "Using this project's folders plus global defaults", sourceText(configurable));
      assertFalse("under the cap there is no warning", warningVisible(configurable));

      // The cap is the field under test: moving it alone must re-render, with no row edit in
      // between to do it for me.
      spinner(configurable).setValue(1);
      assertEquals("the preview is truncated to the cap being edited, not to the stored one",
                   "project/b", previewText(configurable));
      assertTrue("over the cap the warning appears", warningVisible(configurable));
      assertEquals("You have entered 2 unique folders. Only the first 1 will be used.",
                   warningText(configurable));
      assertTrue("the description quotes the cap being edited, not the stored one",
                 descriptionText(configurable).contains("at most 1 folders in total"));

      globalRows(configurable).addRow("global/c");
      assertEquals("a row beyond the cap is not previewed either",
                   "project/b", previewText(configurable));
      assertEquals("You have entered 3 unique folders. Only the first 1 will be used.",
                   warningText(configurable));

      projectRows(configurable).removeRow(0);
      projectRows(configurable).removeRow(0);
      assertEquals("with no project folders the source indicator says so",
                   "Using global defaults only", sourceText(configurable));
    });
  }

  /** FR22/FR33: the description follows the spinner, not only the setting the page opened on. */
  public void testDescriptionFollowsTheSpinnerRatherThanTheStoredSetting() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setMaxFolders(6);
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      assertTrue("the page opens quoting the stored cap",
                 descriptionText(configurable).contains("at most 6 folders in total"));

      spinner(configurable).setValue(20);

      assertTrue("raising the spinner must rewrite the description, not leave a stale cap",
                 descriptionText(configurable).contains("at most 20 folders in total"));
      assertFalse("the old cap is gone", descriptionText(configurable).contains("at most 6"));
    });
  }

  /** FR23: the live preview is wired to the lists' change events, not re-read on save only. */
  public void testRowsDriveThePreviewWhileTheyAreEdited() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(Collections.<String>emptyList());
      projectService().setFolders(Collections.<String>emptyList());
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();

      assertEquals("nothing is configured yet", "", previewText(configurable));

      globalRows(configurable).addRow("docs");
      assertEquals("an appended row reaches the preview through the list's change listener",
                   "docs", previewText(configurable));

      projectRows(configurable).addRow("");
      projectRows(configurable).addRow("   ");
      assertEquals("a blank row is not a folder, so it never reaches the preview",
                   "docs", previewText(configurable));

      projectRows(configurable).setRows(List.of("first", "second"));
      assertEquals("first\nsecond\ndocs", previewText(configurable));
    });
  }

  /** The order of the rows is the rendered order, so moving a row moves it in the preview at once. */
  public void testMovingARowReordersThePreview() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(List.of("global/a"));
      projectService().setFolders(List.of("project/b", "project/c"));
      GrailsCustomFoldersConfigurable configurable = page();
      configurable.createComponent();
      configurable.reset();
      assertEquals("project/b\nproject/c\nglobal/a", previewText(configurable));

      projectRows(configurable).moveDown(0);

      assertEquals("project/c\nproject/b\nglobal/a", previewText(configurable));
      configurable.apply();
      assertEquals("the new order is what is stored", List.of("project/c", "project/b"), projectService().getFolders());
    });
  }

  /** FR23: the panel is thrown away on dispose and rebuilt on the next create, from scratch. */
  public void testDisposeUIResourcesDropsTheBuiltPanel() throws ConfigurationException {
    withGlobalDefaults(() -> {
      appService().setFolders(List.of("global/stored"));
      GrailsCustomFoldersConfigurable configurable = page();

      JComponent first = configurable.createComponent();
      globalRows(configurable).addRow("edited");
      configurable.disposeUIResources();

      JComponent second = configurable.createComponent();
      assertNotNull(second);
      assertNotSame("the disposed panel is not handed back", first, second);
      assertEquals("the rebuilt panel starts from the services again, not from the edited rows",
                   List.of("global/stored"), globalRows(configurable).getRows());
    });
  }

  /**
   * The page also chooses the command line of this project's applications of Grails 10 and later: it opens on the stored
   * choice, an edit makes it modified, and Apply stores it.
   */
  public void testTheCommandLineOfGrails10IsChosenOnThePage() throws ConfigurationException {
    GrailsCommandLineSettings settings = GrailsCommandLineSettings.getInstance(getProject());
    settings.setChoice(GrailsCommandLineSettings.Choice.SHELL);
    try {
      withGlobalDefaults(() -> {
        GrailsCustomFoldersConfigurable configurable = page();
        configurable.createComponent();
        configurable.reset();
        ComboBox<?> choice = commandLineChoice(configurable);

        assertEquals(GrailsCommandLineSettings.Choice.SHELL, choice.getSelectedItem());
        assertEquals("every choice is offered, automatic first", List.of(GrailsCommandLineSettings.Choice.values()), items(choice));
        assertFalse(configurable.isModified());

        choice.setSelectedItem(GrailsCommandLineSettings.Choice.AUTOMATIC);
        assertTrue("another choice alone makes the page modified", configurable.isModified());
        configurable.apply();

        assertEquals(GrailsCommandLineSettings.Choice.AUTOMATIC, settings.getChoice());
        assertFalse(configurable.isModified());
      });
    }
    finally {
      settings.setChoice(GrailsCommandLineSettings.Choice.AUTOMATIC);
    }
    assertEquals("Automatic", GrailsCustomFoldersConfigurable.commandLineText(GrailsCommandLineSettings.Choice.AUTOMATIC));
    assertTrue(GrailsCustomFoldersConfigurable.commandLineText(GrailsCommandLineSettings.Choice.COMMAND_LINE).contains("grails-cli"));
    assertTrue(GrailsCustomFoldersConfigurable.commandLineText(GrailsCommandLineSettings.Choice.SHELL).contains("grails-shell-cli"));
  }

  private static @NotNull ComboBox<?> commandLineChoice(@NotNull GrailsCustomFoldersConfigurable page) {
    ComboBox<?> found = firstOfType(page.createComponent(), ComboBox.class);
    assertNotNull("the page carries the choice of the command line", found);
    return found;
  }

  private static @NotNull List<Object> items(@NotNull ComboBox<?> choice) {
    List<Object> items = new ArrayList<>();
    for (int i = 0; i < choice.getItemCount(); i++) {
      items.add(choice.getItemAt(i));
    }
    return items;
  }

  private @NotNull GrailsCustomFoldersConfigurable page() {
    return new GrailsCustomFoldersConfigurable(getProject());
  }

  private static @NotNull GrailsCustomFoldersAppService appService() {
    return GrailsCustomFoldersAppService.getStaticInstance();
  }

  private @NotNull GrailsCustomFoldersProjectService projectService() {
    return getProject().getService(GrailsCustomFoldersProjectService.class);
  }

  /** The global-defaults list, which the form puts after this project's, the order they render in. */
  private static @NotNull GrailsCustomFoldersList globalRows(@NotNull GrailsCustomFoldersConfigurable page) {
    return rowPanels(page).get(1);
  }

  /** This project's list, which the form puts first. */
  private static @NotNull GrailsCustomFoldersList projectRows(@NotNull GrailsCustomFoldersConfigurable page) {
    return rowPanels(page).get(0);
  }

  private static @NotNull JSpinner spinner(@NotNull GrailsCustomFoldersConfigurable page) {
    JSpinner found = firstOfType(page.createComponent(), JSpinner.class);
    assertNotNull("the page carries a spinner for the cap", found);
    return found;
  }

  private static @NotNull JTextField editorOf(@NotNull GrailsCustomFoldersList rows) {
    JTable table = firstOfType(rows.getComponent(), JTable.class);
    assertNotNull("the list is a table", table);
    Component editor = table.getEditorComponent();
    assertTrue("a row is being edited in a text field: " + editor, editor instanceof JTextField);
    return (JTextField)editor;
  }

  private static int spinnerValue(@NotNull GrailsCustomFoldersConfigurable page) {
    return (Integer)spinner(page).getValue();
  }

  private static @NotNull String previewText(@NotNull GrailsCustomFoldersConfigurable page) {
    JBTextArea area = firstOfType(page.createComponent(), JBTextArea.class);
    assertNotNull("the page previews the effective folders in a text area", area);
    return area.getText();
  }

  private static @NotNull String descriptionText(@NotNull GrailsCustomFoldersConfigurable page) {
    return labelContaining(page, "A relative path is resolved");
  }

  private static @NotNull String labelContaining(@NotNull GrailsCustomFoldersConfigurable page,
                                                 @NotNull String fragment) {
    for (JBLabel label : allOfType(page.createComponent(), JBLabel.class)) {
      if (label.getText() != null && label.getText().contains(fragment)) return label.getText();
    }
    fail("no label containing \"" + fragment + "\"");
    return "";
  }

  private static @NotNull String sourceText(@NotNull GrailsCustomFoldersConfigurable page) {
    return labelWithPrefix(page, "Using ");
  }

  private static @NotNull String warningText(@NotNull GrailsCustomFoldersConfigurable page) {
    return labelWithPrefix(page, "You have entered ");
  }

  private static boolean warningVisible(@NotNull GrailsCustomFoldersConfigurable page) {
    JBLabel label = labelFor(page, "You have entered ");
    return label != null && label.isVisible();
  }

  private static @NotNull String labelWithPrefix(@NotNull GrailsCustomFoldersConfigurable page,
                                                 @NotNull String prefix) {
    JBLabel label = labelFor(page, prefix);
    assertNotNull("no label starting with \"" + prefix + "\"", label);
    return label.getText();
  }

  private static @Nullable JBLabel labelFor(@NotNull GrailsCustomFoldersConfigurable page, @NotNull String prefix) {
    for (JBLabel label : allOfType(page.createComponent(), JBLabel.class)) {
      if (label.getText() != null && label.getText().startsWith(prefix)) return label;
    }
    return null;
  }

  private static @NotNull List<GrailsCustomFoldersList> rowPanels(@NotNull GrailsCustomFoldersConfigurable page) {
    List<GrailsCustomFoldersList> rows = allOfType(page.createComponent(), GrailsCustomFoldersList.class);
    assertEquals("the page holds one list for this project and one for the global defaults", 2, rows.size());
    return rows;
  }

  private static <T> @Nullable T firstOfType(@NotNull JComponent root, @NotNull Class<T> type) {
    List<T> found = allOfType(root, type);
    return found.isEmpty() ? null : found.get(0);
  }

  private static <T> @NotNull List<T> allOfType(@NotNull JComponent root, @NotNull Class<T> type) {
    List<T> found = new ArrayList<>();
    collectOfType(root, type, found);
    return found;
  }

  private static <T> void collectOfType(@NotNull JComponent root, @NotNull Class<T> type, @NotNull List<T> found) {
    if (type.isInstance(root)) {
      found.add(type.cast(root));
    }
    for (Component child : root.getComponents()) {
      if (child instanceof JComponent) {
        collectOfType((JComponent)child, type, found);
      }
    }
  }

  /**
   * Runs {@code body} with the global defaults left as it found them. They are application state,
   * so leaving them mutated here would change the effective folders of every later test in the run.
   */
  private static void withGlobalDefaults(
    @NotNull ThrowableRunnable<ConfigurationException> body) throws ConfigurationException {
    GrailsCustomFoldersAppService appService = appService();
    List<String> original = new ArrayList<>(appService.getFolders());
    int originalMax = appService.getMaxFolders();
    try {
      body.run();
    }
    finally {
      appService.setFolders(original);
      appService.setMaxFolders(originalMax);
    }
  }
}
