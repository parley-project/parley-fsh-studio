/**
*	Copyright 2024 Tony Bringardner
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

import us.bringardner.swing.gradient.GradientLook;
import us.bringardner.fsh.debug.Breakpoint;
import us.bringardner.fsh.studio.core.BreakpointHelp;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;

public class BreakpointPropertiesDialog extends JDialog {

	private static final long serialVersionUID = 1L;
	private final JPanel contentPanel = new JPanel();
	/** the hit number (1 or more) */
	private JSpinner hitCountTextField;
	private boolean cancel;
	private JTextArea conditionalTextArea;
	private javax.swing.JTextField logMessageField;
	private JCheckBox enabledCheckBox;
	private JCheckBox hitCountCheckBox;
	private JCheckBox conditionalCheckBox;
	private JButton deleteButton;
	private Component horizontalStrut;
	private boolean delete;

	/**
	 * The names of the script's variables to complete in the condition and log message boxes,
	 * asked for each time a list is shown (call it before showDialog).
	 */
	public void setVariableNames(java.util.function.Supplier<? extends java.util.Collection<String>> names) {
		VariableCompletion.install(conditionalTextArea, names);
		VariableCompletion.install(logMessageField, names);
	}

	public boolean isDelete() {
		return delete;
	}

	/**
	 * Launch the application.
	 */
	public static void main(String[] args) {
		try {
			BreakpointPropertiesDialog dialog = new BreakpointPropertiesDialog();
			dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
			dialog.setVisible(true);
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	/**
	 * Create the dialog.
	 */
	public BreakpointPropertiesDialog() {
		// (wide enough for OK, Delete and Cancel in a row)
		setBounds(100, 100, 290, 311);
		getContentPane().setLayout(new BorderLayout());
		contentPanel.setBorder(new EmptyBorder(5, 5, 5, 5));
		getContentPane().add(contentPanel, BorderLayout.CENTER);
		contentPanel.setLayout(null);

		enabledCheckBox = new JCheckBox("Enabled");
		enabledCheckBox.setBounds(6, 6, 128, 23);
		contentPanel.add(enabledCheckBox);

		// how the condition and the hit count stop it (the Debug Adapter Protocol's rules)
		JButton infoButton = new JButton(new javax.swing.ImageIcon(BreakpointPropertiesDialog.class.getResource("/img/info.png")));
		infoButton.setToolTipText(BreakpointHelp.TITLE);
		infoButton.setBounds(246, 4, 28, 26);
		infoButton.addActionListener(e->showHelp(this));
		contentPanel.add(infoButton);

		hitCountCheckBox = new JCheckBox("Stop from hit number");
		hitCountCheckBox.setToolTipText(Breakpoint.HIT_COUNT_HINT);
		hitCountCheckBox.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				hitCountTextField.setVisible(hitCountCheckBox.isSelected());
			}
		});
		hitCountCheckBox.setBounds(6, 42, 180, 23);
		contentPanel.add(hitCountCheckBox);

		hitCountTextField = new JSpinner(new SpinnerNumberModel(1, 1, 1_000_000, 1));
		hitCountTextField.setToolTipText(Breakpoint.HIT_COUNT_HINT);
		hitCountTextField.setVisible(false);
		hitCountTextField.setBounds(190, 41, 84, 26);
		contentPanel.add(hitCountTextField);

		conditionalCheckBox = new JCheckBox("Stop when the expression is true");
		conditionalCheckBox.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				setConditionEnabled(conditionalCheckBox.isSelected());
			}
		});
		conditionalCheckBox.setBounds(6, 75, 268, 23);
		contentPanel.add(conditionalCheckBox);

		conditionalTextArea = new JTextArea() {
			private static final long serialVersionUID = 1L;

			/** an example, in grey, while the box is empty */
			@Override
			protected void paintComponent(java.awt.Graphics g) {
				super.paintComponent(g);
				if( getText().isEmpty()) {
					java.awt.Insets in = getInsets();
					g.setColor(java.awt.Color.GRAY);
					g.setFont(getFont());
					g.drawString(Breakpoint.CONDITION_EXAMPLE, in.left+2, in.top+g.getFontMetrics().getAscent());
				}
			}
		};
		conditionalTextArea.setToolTipText("A command, as for if: the breakpoint stops when it succeeds (e.g. "+Breakpoint.CONDITION_EXAMPLE+")");
		conditionalTextArea.setBounds(6, 110, 268, 71);
		// always shown; it can be typed in when the box above is checked
		setConditionEnabled(false);
		conditionalTextArea.setLineWrap(true);
		conditionalTextArea.setBorder(javax.swing.BorderFactory.createLineBorder(java.awt.Color.LIGHT_GRAY));
		contentPanel.add(conditionalTextArea);

		JLabel logLabel = new JLabel("Log message (the script doesn't stop):");
		logLabel.setBounds(6, 188, 268, 18);
		contentPanel.add(logLabel);

		logMessageField = new javax.swing.JTextField();
		logMessageField.setToolTipText(BreakpointHelp.LOG_MESSAGE_HINT);
		logMessageField.setBounds(6, 208, 268, 26);
		contentPanel.add(logMessageField);

		JPanel buttonPane = new JPanel();
		buttonPane.setLayout(new FlowLayout(FlowLayout.CENTER));
		getContentPane().add(buttonPane, BorderLayout.SOUTH);

		JButton okButton = new JButton("OK");
		okButton.setToolTipText("Save");
		okButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				dispose();
			}
		});
		buttonPane.add(okButton);
		getRootPane().setDefaultButton(okButton);


		JButton cancelButton = new JButton("Cancel");
		cancelButton.addActionListener(new ActionListener() {
			

			public void actionPerformed(ActionEvent e) {
				cancel = true;
				dispose();
			}
		});
		
		horizontalStrut = Box.createHorizontalStrut(20);
		buttonPane.add(horizontalStrut);
		
		deleteButton = new JButton("Delete");
		deleteButton.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				delete = true;
				dispose();
			}
		});
		buttonPane.add(deleteButton);
		
		Component horizontalStrut_1 = Box.createHorizontalStrut(20);
		buttonPane.add(horizontalStrut_1);
		cancelButton.setActionCommand("Cancel");
		buttonPane.add(cancelButton);
		
		contentPanel. addKeyListener(new KeyAdapter() {
			@Override
			public void keyTyped(KeyEvent e) {
				System.out.println(e.getKeyCode());
				if( e.getKeyCode() == KeyEvent.VK_ESCAPE) {// 6 == F
					cancel = true;
					dispose();
				}
			}
		});

		// the gradient look (swing-widgets' GradientLook), as in parley-files-viewer
		GradientLook.apply(this);
	}
	
	/**
	 * 
	 * @param bp
	 * @param parent
	 * @param y 
	 * @param x 
	 * @return true is the user did not cancel action
	 */
	public boolean showDialog(Breakpoint bp, Component parent, int x, int y) {
		cancel = false;
		enabledCheckBox.setSelected(bp.isEnabled(false));
		hitCountCheckBox.setSelected(bp.isHitCount());
		hitCountTextField.setValue(Math.max(1, bp.getHitCount()));
		hitCountTextField.setVisible(bp.isHitCount());
		conditionalCheckBox.setSelected(bp.isConditional());
		conditionalTextArea.setText(bp.getCondition());
		setConditionEnabled(bp.isConditional());
		logMessageField.setText(bp.getLogMessage());
		setModal(true);
		setLocation(x, y);
		setVisible(true);
		if( !cancel ) {
			bp.setEnabled(enabledCheckBox.isSelected());
			bp.setHitCount(hitCountCheckBox.isSelected());
			if(hitCountCheckBox.isSelected() ) {
				try {
					// (what was typed, if it wasn't committed with Enter)
					hitCountTextField.commitEdit();
				} catch (java.text.ParseException e) {
					// not a number: the last good one stays
				}
				bp.setHitCount((Integer) hitCountTextField.getValue());
			} else {
				bp.setHitCount(-1);
			}
			bp.setConditional(conditionalCheckBox.isSelected());
			bp.setCondition(conditionalTextArea.getText());
			bp.setLogMessage(logMessageField.getText().trim());
		}
		
		return !cancel;
	}

	/** The condition box can be typed in, or (greyed) not. */
	private void setConditionEnabled(boolean on) {
		conditionalTextArea.setEnabled(on);
		conditionalTextArea.setBackground(on ? java.awt.Color.WHITE : new java.awt.Color(0xEEEEEE));
	}

	/**
	 * The info button: how a breakpoint's condition and hit count stop it, as the Debug Adapter
	 * Protocol says, with the specification's reference (and a button that opens it).
	 */
	static void showHelp(java.awt.Component parent) {
		javax.swing.JTextArea text = new javax.swing.JTextArea(BreakpointHelp.TEXT, 24, 60);
		text.setEditable(false);
		text.setLineWrap(true);
		text.setWrapStyleWord(true);
		text.setCaretPosition(0);
		Object[] options = {"Open the Specification", "OK"};
		int choice = javax.swing.JOptionPane.showOptionDialog(parent, new javax.swing.JScrollPane(text), BreakpointHelp.TITLE,
				javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.INFORMATION_MESSAGE,
				new javax.swing.ImageIcon(BreakpointPropertiesDialog.class.getResource("/img/info@2x.png")), options, options[1]);
		if( choice == 0 ) {
			try {
				java.awt.Desktop.getDesktop().browse(new java.net.URI(BreakpointHelp.SPEC_URL));
			} catch (Exception e) {
				javax.swing.JOptionPane.showMessageDialog(parent, "Couldn't open "+BreakpointHelp.SPEC_URL+"\n"+e.getMessage());
			}
		}
	}
}
