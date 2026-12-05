/**
 *	Copyright 2026 Tony Bringardner
 *
 *	Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. 
 *	You may obtain a copy of the License at
 *
 *	http://www.apache.org/licenses/LICENSE-2.0
 *
 *	Unless required by applicable law or agreed to in writing, software distributed under the License is distributed 
 *	on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for 
 *	the specific language governing permissions and limitations under the License.
 */
package us.bringardner.fsh.studio;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

import us.bringardner.fsh.debug.RunSettings;
import us.bringardner.fsh.debug.RunSettingsStore;

/**
 * Run &gt; Run Settings...: the arguments and the working directory the script is started with, here
 * or on another machine's adapter. There is no Browse for the working directory, since it is a folder
 * on the machine the script runs on, which may not be this one. Save to file and Load from file keep
 * the settings in a run settings file (the format fshdb's {@code --settings} reads); the file is on
 * this machine. OK gives the settings; closing the dialog any other way gives nothing.
 */
public class RunSettingsDialog extends JDialog {

	private static final long serialVersionUID = 1L;

	final JTextField arguments = new JTextField(30);
	final JTextField workingDirectory = new JTextField(30);
	final JButton saveButton = new JButton("Save to file...");
	final JButton loadButton = new JButton("Load from file...");
	final JButton okButton = new JButton("OK");
	final JButton cancelButton = new JButton("Cancel");
	private final String scriptName;
	// (the redirects have no place here; they are kept as they are and travel with a file)
	private RunSettings current;
	private RunSettings result;

	/**
	 * @param scriptName what the script is called in a run settings file (its path, or "fsh")
	 * @param current the settings now: the dialog changes the arguments and the working directory
	 */
	public RunSettingsDialog(Window owner, String scriptName, RunSettings current) {
		super(owner, "Run Settings", ModalityType.APPLICATION_MODAL);
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);
		this.scriptName = scriptName;
		this.current = current;
		show(current);

		JPanel form = new JPanel(new GridBagLayout());
		form.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(3, 3, 3, 3);
		c.anchor = GridBagConstraints.WEST;
		c.gridx = 0;
		c.gridy = 0;
		form.add(new JLabel("Arguments"), c);
		c.gridx = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		form.add(arguments, c);
		c.gridx = 0;
		c.gridy = 1;
		c.weightx = 0;
		c.fill = GridBagConstraints.NONE;
		form.add(new JLabel("Working directory"), c);
		c.gridx = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		form.add(workingDirectory, c);
		c.gridx = 1;
		c.gridy = 2;
		JLabel note = new JLabel("A folder on the machine the script runs on; blank for its own.");
		note.setFont(note.getFont().deriveFont(note.getFont().getSize2D() - 1));
		form.add(note, c);

		JPanel files = new JPanel(new FlowLayout(FlowLayout.LEFT));
		files.add(saveButton);
		files.add(loadButton);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
		buttons.add(cancelButton);
		buttons.add(okButton);
		JPanel south = new JPanel(new BorderLayout());
		south.add(files, BorderLayout.WEST);
		south.add(buttons, BorderLayout.EAST);

		setLayout(new BorderLayout());
		add(form, BorderLayout.CENTER);
		add(south, BorderLayout.SOUTH);

		saveButton.setToolTipText("Keep these settings in a run settings file (fshdb --settings reads it)");
		loadButton.setToolTipText("Take the settings from a run settings file");
		saveButton.addActionListener(e -> save());
		loadButton.addActionListener(e -> load());
		okButton.addActionListener(e -> {
			result = now();
			dispose();
		});
		cancelButton.addActionListener(e -> dispose());
		getRootPane().setDefaultButton(okButton);
		pack();
		setLocationRelativeTo(owner);
	}

	private void show(RunSettings s) {
		arguments.setText(s.arguments());
		workingDirectory.setText(s.workingDirectory());
	}

	/** The settings as the fields have them. */
	RunSettings now() {
		return new RunSettings(arguments.getText(), current.stdIn(), current.stdOut(), current.stdErr(), workingDirectory.getText());
	}

	private void save() {
		JFileChooser fc = new JFileChooser();
		fc.setDialogTitle("Save run settings");
		if( fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION ) {
			return;
		}
		File file = fc.getSelectedFile();
		try {
			RunSettingsStore.writeFile(file, scriptName, now());
		} catch (Exception e) {
			JOptionPane.showMessageDialog(this, "Can't save "+file+": "+e.getMessage(), "Run Settings", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void load() {
		JFileChooser fc = new JFileChooser();
		fc.setDialogTitle("Load run settings");
		if( fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION ) {
			return;
		}
		File file = fc.getSelectedFile();
		try {
			RunSettings loaded = RunSettingsStore.readFile(file);
			current = loaded;
			show(loaded);
		} catch (Exception e) {
			JOptionPane.showMessageDialog(this, "Can't read "+file+": "+e.getMessage(), "Run Settings", JOptionPane.ERROR_MESSAGE);
		}
	}

	/** Shows the dialog and waits. @return the settings OK was chosen with, or null */
	public RunSettings choose() {
		result = null;
		setVisible(true);
		return result;
	}
}
