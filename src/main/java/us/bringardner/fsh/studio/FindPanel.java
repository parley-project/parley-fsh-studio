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

import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import us.bringardner.fsh.studio.core.TextSearch;

/**
 * The find and replace bar across the top of an editor (as in Eclipse), in place of the old find
 * dialog. Typing in Find looks as you type; Enter (Shift+Enter) goes to the next (previous) match;
 * Esc closes the bar. The Replace row opens with the arrow at the left, or from Edit > Replace.
 * The search itself is TextAreaFind's.
 */
public class FindPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	/** what a Find that finds nothing tints its box */
	private static final Color NOT_FOUND = new Color(255, 200, 200);

	private final JTextArea area;
	private final TextAreaFind search;

	private final DefaultComboBoxModel<String> findModel = new DefaultComboBoxModel<String>();
	private final DefaultComboBoxModel<String> replaceModel = new DefaultComboBoxModel<String>();
	private final JComboBox<String> findBox = new JComboBox<String>(findModel);
	private final JComboBox<String> replaceBox = new JComboBox<String>(replaceModel);
	private final JTextField findField;
	private final JTextField replaceField;

	private final JToggleButton expand = new JToggleButton("▸");
	private final JToggleButton caseButton = new JToggleButton("Aa");
	private final JToggleButton wordButton = new JToggleButton("Ab|");
	private final JToggleButton regexButton = new JToggleButton(".*");
	private final JToggleButton wrapButton = new JToggleButton("Wrap", true);
	private final JToggleButton selectionButton = new JToggleButton("In selection");
	private final JButton replaceButton = new JButton("Replace");
	private final JButton replaceFindButton = new JButton("Replace/Find");
	private final JButton replaceAllButton = new JButton("Replace All");
	private final JLabel status = new JLabel("", SwingConstants.RIGHT);

	/** the Replace row's parts, shown only when it is open */
	private final JComponent[] replaceRow;

	/** where a look-as-you-type starts: where the selection started when the last Find was done */
	private int searchFrom;
	/** true while the boxes are being set from code (not typed in) */
	private boolean updating;
	/** the Find box's colors before it was tinted, or null when it isn't tinted */
	private Color[] untinted;

	/** The bar for area (hidden until showPanel). */
	public FindPanel(JTextArea area) {
		this.area = area;
		search = new TextAreaFind(area);
		findBox.setEditable(true);
		findBox.setMaximumRowCount(20);
		replaceBox.setEditable(true);
		replaceBox.setMaximumRowCount(20);
		findField = (JTextField) findBox.getEditor().getEditorComponent();
		replaceField = (JTextField) replaceBox.getEditor().getEditorComponent();

		setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(0, 0, 1, 0, separatorColor()),
				BorderFactory.createEmptyBorder(3, 4, 3, 4)));
		setLayout(new GridBagLayout());

		expand.setToolTipText("Show or hide Replace");
		caseButton.setToolTipText("Case sensitive");
		wordButton.setToolTipText("Whole word");
		regexButton.setToolTipText("Regular expression");
		wrapButton.setToolTipText("Wrap search");
		selectionButton.setToolTipText("Only in the lines that are selected now");
		JButton previous = new JButton("↑");
		previous.setToolTipText("Find previous (Shift+Enter)");
		JButton next = new JButton("↓");
		next.setToolTipText("Find next (Enter)");
		JButton close = new JButton("×");
		close.setToolTipText("Close (Esc)");
		for(AbstractButton b : new AbstractButton[] {expand, caseButton, wordButton, regexButton, wrapButton,
				selectionButton, replaceButton, replaceFindButton, replaceAllButton, previous, next, close}) {
			b.setMargin(new Insets(1, 6, 1, 6));
			b.setFocusable(b instanceof JButton);
		}

		JPanel findButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
		findButtons.setOpaque(false);
		findButtons.add(previous);
		findButtons.add(next);
		findButtons.add(caseButton);
		findButtons.add(wordButton);
		findButtons.add(regexButton);
		findButtons.add(wrapButton);
		findButtons.add(selectionButton);

		JPanel replaceButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
		replaceButtons.setOpaque(false);
		replaceButtons.add(replaceButton);
		replaceButtons.add(replaceFindButton);
		replaceButtons.add(replaceAllButton);

		status.setPreferredSize(new java.awt.Dimension(150, status.getPreferredSize().height));

		GridBagConstraints c = new GridBagConstraints();
		c.gridy = 0;
		c.insets = new Insets(1, 2, 1, 2);
		c.fill = GridBagConstraints.HORIZONTAL;
		c.gridx = 0;
		add(expand, c);
		c.gridx = 1;
		c.weightx = 1;
		add(findBox, c);
		c.weightx = 0;
		c.gridx = 2;
		add(findButtons, c);
		c.gridx = 3;
		add(status, c);
		c.gridx = 4;
		add(close, c);

		c.gridy = 1;
		c.gridx = 1;
		c.weightx = 1;
		add(replaceBox, c);
		c.weightx = 0;
		c.gridx = 2;
		add(replaceButtons, c);
		replaceRow = new JComponent[] {replaceBox, replaceButtons};
		setReplaceOpen(false);

		expand.addActionListener(e->setReplaceOpen(expand.isSelected()));
		previous.addActionListener(e->find(false));
		next.addActionListener(e->find(true));
		close.addActionListener(e->hidePanel());
		replaceButton.addActionListener(e->replace(false));
		replaceFindButton.addActionListener(e->replace(true));
		replaceAllButton.addActionListener(e->replaceAll());
		selectionButton.addActionListener(e->{
			search.setScope(selectionButton.isSelected());
			lookAsYouType();
		});
		for(AbstractButton b : new AbstractButton[] {caseButton, wordButton, regexButton, wrapButton}) {
			b.addActionListener(e->lookAsYouType());
		}

		findField.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				typed();
			}
			@Override
			public void removeUpdate(DocumentEvent e) {
				typed();
			}
			@Override
			public void changedUpdate(DocumentEvent e) {
			}
		});
		findField.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				if( e.getKeyCode() == KeyEvent.VK_ENTER && !findBox.isPopupVisible()) {
					e.consume();
					find(!e.isShiftDown());
				}
			}
		});
		replaceField.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				if( e.getKeyCode() == KeyEvent.VK_ENTER && !replaceBox.isPopupVisible()) {
					e.consume();
					replace(true);
				}
			}
		});
		// Esc anywhere in the bar closes it (a list that is open takes the first Esc)
		getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeFind");
		getActionMap().put("closeFind", new javax.swing.AbstractAction() {
			private static final long serialVersionUID = 1L;

			@Override
			public void actionPerformed(java.awt.event.ActionEvent e) {
				if( findBox.isPopupVisible() ) {
					findBox.hidePopup();
				} else if( replaceBox.isPopupVisible() ) {
					replaceBox.hidePopup();
				} else {
					hidePanel();
				}
			}
		});
		setVisible(false);
	}

	private static Color separatorColor() {
		Color ret = UIManager.getColor("Separator.foreground");
		return ret == null ? Color.gray : ret;
	}

	TextSearch.Options options() {
		return new TextSearch.Options(caseButton.isSelected(), wordButton.isSelected(),
				regexButton.isSelected(), wrapButton.isSelected());
	}

	/** Open or close the Replace row. */
	private void setReplaceOpen(boolean open) {
		expand.setSelected(open);
		expand.setText(open ? "▾" : "▸");
		for(JComponent c : replaceRow) {
			c.setVisible(open);
		}
		revalidate();
		repaint();
	}

	/** true if the Replace row is open */
	boolean isReplaceOpen() {
		return expand.isSelected();
	}

	/** the Find box's text field (what is typed in it is looked for as it is typed) */
	JTextField findField() {
		return findField;
	}

	/** the Replace box's text field */
	JTextField replaceField() {
		return replaceField;
	}

	/** true while the search is limited to the lines that were selected (they are marked) */
	boolean hasScope() {
		return search.hasScope();
	}

	/** the status: what the last search found */
	String statusText() {
		return status.getText();
	}

	/** the text in the Find box */
	String findText() {
		return findField.getText();
	}

	/** the text in the Replace box */
	String replaceText() {
		return replaceField.getText();
	}

	/**
	 * Edit > Find... (or, replace, Edit > Replace...): the bar is shown, with the selection (if it is
	 * on one line) to find, and the cursor in the Find (or Replace) box.
	 */
	public void showPanel(boolean replace) {
		String sel = area.getSelectedText();
		if( sel != null && !sel.isEmpty() && sel.indexOf('\n') < 0 ) {
			setText(findField, sel);
		}
		if( replace ) {
			setReplaceOpen(true);
		}
		searchFrom = area.getSelectionStart();
		setVisible(true);
		revalidate();
		JTextField field = replace ? replaceField : findField;
		SwingUtilities.invokeLater(()->{
			field.requestFocusInWindow();
			field.selectAll();
		});
	}

	/** Esc: the bar goes, the lines that were searched are no longer marked, and the editor has the focus. */
	public void hidePanel() {
		search.setScope(false);
		selectionButton.setSelected(false);
		setStatus("", false);
		setVisible(false);
		revalidate();
		area.requestFocusInWindow();
	}

	/**
	 * Edit > Find Next (or Find Previous): the next match after the selection of what was last looked
	 * for; the bar opens if there has been nothing to look for yet.
	 * @return true if one was found
	 */
	public boolean find(boolean forward) {
		String query = findText();
		if( query.isEmpty() ) {
			showPanel(false);
			return false;
		}
		remember(findModel, findField);
		boolean ret = search.find(query, forward, options());
		report();
		if( ret ) {
			searchFrom = area.getSelectionStart();
		} else if( !isVisible() ) {
			Toolkit.getDefaultToolkit().beep();
		}
		return ret;
	}

	/** Replace: the selection, if it is a match; then (Replace/Find) the next one. */
	private void replace(boolean andFind) {
		String query = findText();
		if( query.isEmpty() ) {
			return;
		}
		remember(findModel, findField);
		remember(replaceModel, replaceField);
		search.replace(query, replaceText(), andFind, options());
		report();
		searchFrom = area.getSelectionStart();
	}

	/** Replace All */
	private void replaceAll() {
		String query = findText();
		if( query.isEmpty() ) {
			return;
		}
		remember(findModel, findField);
		remember(replaceModel, replaceField);
		search.replaceAll(query, replaceText(), options());
		report();
		searchFrom = area.getSelectionStart();
	}

	/** something was typed in the Find box */
	private void typed() {
		if( !updating ) {
			lookAsYouType();
		}
	}

	/**
	 * Finds the first match from where the last find started, as the query is typed (or an option
	 * changes), so the match follows the typing instead of moving on past it.
	 */
	private void lookAsYouType() {
		String query = findText();
		area.setCaretPosition(Math.min(searchFrom, area.getDocument().getLength()));
		if( query.isEmpty() ) {
			setStatus("", false);
			return;
		}
		search.find(query, true, options());
		report();
	}

	/** the status shows what the last search found; the Find box is tinted if nothing matched */
	private void report() {
		String result = search.result();
		setStatus(result, result.equals("Not found") || result.startsWith("Bad"));
	}

	private void setStatus(String text, boolean failed) {
		status.setText(text);
		if( failed && untinted == null ) {
			untinted = new Color[] {findField.getBackground(), findField.getForeground()};
			findField.setBackground(NOT_FOUND);
			findField.setForeground(Color.black);
		} else if( !failed && untinted != null ) {
			findField.setBackground(untinted[0]);
			findField.setForeground(untinted[1]);
			untinted = null;
		}
	}

	/** s in the field, without looking for it */
	private void setText(JTextField field, String s) {
		boolean was = updating;
		updating = true;
		try {
			field.setText(s);
		} finally {
			updating = was;
		}
	}

	/**
	 * What is in the field first in its box's list (once). The model gives the box another selection
	 * as its items move, which would change the text, so the text is put back.
	 */
	private void remember(DefaultComboBoxModel<String> model, JTextField field) {
		String s = field.getText();
		if( s.isEmpty() ) {
			return;
		}
		int at = model.getIndexOf(s);
		if( at == 0 ) {
			return;
		}
		boolean was = updating;
		updating = true;
		try {
			if( at > 0 ) {
				model.removeElementAt(at);
			}
			model.insertElementAt(s, 0);
			field.setText(s);
		} finally {
			updating = was;
		}
	}
}
