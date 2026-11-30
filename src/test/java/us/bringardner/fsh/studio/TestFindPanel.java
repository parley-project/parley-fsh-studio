package us.bringardner.fsh.studio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The find bar across the top of the editor (FindPanel): look as you type, next and previous, replace, close. */
public class TestFindPanel {

	@BeforeAll
	public static void headless() {
		System.setProperty("java.awt.headless", "true");
	}

	private static FshStudioTextArea area(String text) {
		FshStudioTextArea area = new FshStudioTextArea(10, 40);
		area.setText(text);
		area.setCaretPosition(0);
		return area;
	}

	private static String selected(FshStudioTextArea area) {
		return area.getSelectionStart()+"-"+area.getSelectionEnd();
	}

	@Test
	public void isHiddenUntilShown() {
		FindPanel p = new FindPanel(area("echo one\n"));
		assertFalse(p.isVisible());
		p.showPanel(false);
		assertTrue(p.isVisible());
		assertFalse(p.isReplaceOpen());
		p.hidePanel();
		assertFalse(p.isVisible());
	}

	@Test
	public void findsAsItIsTyped() {
		FshStudioTextArea area = area("echo one\necho two\necho three\n");
		FindPanel p = new FindPanel(area);
		p.showPanel(false);
		p.findField().setText("t");
		assertEquals("14-15", selected(area));
		// more typing stays on the match (it doesn't move on past it)
		p.findField().setText("tw");
		assertEquals("14-16", selected(area));
		p.findField().setText("twx");
		assertEquals("Not found", p.statusText());
		p.findField().setText("two");
		assertEquals("14-17", selected(area));
		assertEquals("1 match", p.statusText());
	}

	@Test
	public void nextAndPreviousMoveThroughTheMatches() {
		FshStudioTextArea area = area("echo one\necho two\necho three\n");
		FindPanel p = new FindPanel(area);
		p.showPanel(false);
		p.findField().setText("echo");
		assertEquals("0-4", selected(area));
		assertTrue(p.find(true));
		assertEquals("9-13", selected(area));
		assertTrue(p.find(true));
		assertEquals("18-22", selected(area));
		assertTrue(p.find(false));
		assertEquals("9-13", selected(area));
	}

	@Test
	public void findNextWithNothingToFindOpensTheBar() {
		FindPanel p = new FindPanel(area("echo one\n"));
		assertFalse(p.find(true));
		assertTrue(p.isVisible());
	}

	@Test
	public void theSelectionOnOneLineIsWhatIsFound() {
		FshStudioTextArea area = area("echo one\necho two\n");
		area.select(14, 17);
		FindPanel p = new FindPanel(area);
		p.showPanel(false);
		assertEquals("two", p.findText());
		assertEquals("14-17", selected(area));
	}

	@Test
	public void replaceRowReplacesAndReplacesAll() {
		FshStudioTextArea area = area("echo one\necho two\necho three\n");
		FindPanel p = new FindPanel(area);
		p.showPanel(true);
		assertTrue(p.isReplaceOpen());
		p.findField().setText("echo");
		p.replaceField().setText("print");
		button(p, "Replace").doClick();
		assertEquals("print one\necho two\necho three\n", area.getText());
		button(p, "Replace All").doClick();
		assertEquals("print one\nprint two\nprint three\n", area.getText());
		assertEquals("Replaced 2", p.statusText());
	}

	@Test
	public void closingTakesTheSelectedLinesHighlightAway() {
		FshStudioTextArea area = area("echo one\necho two\necho three\n");
		area.select(9, 12);
		FindPanel p = new FindPanel(area);
		p.showPanel(false);
		javax.swing.AbstractButton in = button(p, "In selection");
		in.doClick();
		assertTrue(p.hasScope());
		p.hidePanel();
		assertFalse(p.hasScope());
		assertFalse(in.isSelected());
	}

	private static javax.swing.AbstractButton button(java.awt.Container c, String text) {
		for(java.awt.Component k : c.getComponents()) {
			if( k instanceof javax.swing.AbstractButton && text.equals(((javax.swing.AbstractButton)k).getText())) {
				return (javax.swing.AbstractButton) k;
			}
			if( k instanceof java.awt.Container ) {
				javax.swing.AbstractButton ret = button((java.awt.Container)k, text);
				if( ret != null ) {
					return ret;
				}
			}
		}
		return null;
	}
}
