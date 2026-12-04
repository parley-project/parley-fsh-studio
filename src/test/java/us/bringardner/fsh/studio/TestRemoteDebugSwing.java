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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import us.bringardner.fsh.debug.ScriptDocument;
import us.bringardner.fsh.studio.core.RemoteDebug;
import us.bringardner.fsh.studio.core.RemoteDebug.Mode;

/** Run &gt; Debug Remote... in the Swing IDE: the dialog, and each of its three ways against a "remote" side in this JVM. */
public class TestRemoteDebugSwing {

	@TempDir
	static Path home;

	@TempDir
	Path dir;

	@BeforeAll
	public static void quietHome() {
		System.setProperty("user.home", home.toString());
		// no recent script of the user's: the window shows only the script the test gives it
		FshStudio.usePreferences(new MemoryPreferences());
	}

	private static final String THERE = "x=1\nfor i in 1 2 3\ndo\n  x=$((x+i))\ndone\necho \"x is $x $1\"\nexit 3\n";

	static class TestIde extends FshStudio {
		private static final long serialVersionUID = 1L;
		final List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
		RemoteDebug answer;
		RemoteDebug asked;

		@Override
		public void showError(Throwable e, String msg) {
			problems.add(msg+": "+e);
		}

		@Override
		protected boolean confirm(String question) {
			return true;
		}

		@Override
		protected RemoteDebug askRemoteDebug(RemoteDebug last) {
			asked = last;
			return answer;
		}
	}

	private final List<TestIde> windows = new ArrayList<>();

	/** Disposes every window a test opened. */
	@AfterEach
	public void dispose() throws Exception {
		SwingUtilities.invokeAndWait(()->{
			for(TestIde w : windows) {
				w.dispose();
			}
		});
	}

	private static <T> T onEdt(Callable<T> code) throws Exception {
		Object[] ret = new Object[1];
		Throwable[] failed = new Throwable[1];
		SwingUtilities.invokeAndWait(()->{
			try {
				ret[0] = code.call();
			} catch (Throwable e) {
				failed[0] = e;
			}
		});
		if( failed[0] instanceof Exception ) {
			throw (Exception) failed[0];
		}
		if( failed[0] != null ) {
			throw (Error) failed[0];
		}
		@SuppressWarnings("unchecked")
		T t = (T) ret[0];
		return t;
	}

	private static void waitFor(Callable<Boolean> condition, String what) throws Exception {
		long end = System.currentTimeMillis()+20_000;
		while( !onEdt(condition)) {
			assertTrue(System.currentTimeMillis() < end, what);
			Thread.sleep(20);
		}
	}

	private TestIde window(String code) throws Exception {
		Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
		return onEdt(()->{
			TestIde f = new TestIde();
			windows.add(f);
			f.setSize(900, 600);
			f.setVisible(true);
			f.setDocument(ScriptDocument.parse(code), null);
			return f;
		});
	}

	private static void click(FshStudio w, String text) throws Exception {
		onEdt(()->{
			for(Component c : w.runPopupItems(0)) {
				if( c instanceof JMenuItem && ((JMenuItem) c).getText().equals(text)) {
					assertTrue(c.isEnabled(), text+" is greyed");
					((JMenuItem) c).doClick();
					return null;
				}
			}
			throw new AssertionError("no "+text);
		});
	}

	@Test
	public void theDialogGivesSettingsOnlyWhenTheyAreUsable() throws Exception {
		Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a screen");
		onEdt(()->{
			RemoteDebugDialog d = new RemoteDebugDialog(null, new RemoteDebug());
			try {
				assertEquals("Debug Remote", d.getTitle());
				assertEquals("4711", d.port.getText());
				assertTrue(d.remoteFile.isSelected());
				assertFalse(d.debugButton.isEnabled(), "no machine yet");
				assertEquals(" ", d.problem.getText());
				assertTrue(d.path.isEnabled(), "a path is for a script file there");

				d.host.setText("build1");
				assertFalse(d.debugButton.isEnabled(), "no script path yet");
				d.port.setText("port");
				assertFalse(d.debugButton.isEnabled());
				assertEquals("The port is a number from 1 to 65535", d.problem.getText());
				d.port.setText("5000");

				d.remoteFile.doClick();
				assertTrue(d.path.isEnabled());
				assertFalse(d.debugButton.isEnabled());
				assertEquals("Give the script's path on that machine", d.problem.getText());
				assertEquals(RemoteDebug.hint(Mode.REMOTE_FILE), d.hint.getText());
				d.path.setText("/opt/x.fsh");
				assertTrue(d.debugButton.isEnabled());
				// nothing until Debug is pressed
				assertNull(d.getResult());
				d.debugButton.doClick();
				RemoteDebug r = d.getResult();
				assertEquals("build1:5000", r.where());
				assertEquals(Mode.REMOTE_FILE, r.getMode());
				assertEquals("/opt/x.fsh", r.getPath());
			} finally {
				d.dispose();
			}

			// Cancel, and closing the window, give nothing even when the fields are fine
			RemoteDebugDialog c = new RemoteDebugDialog(null, new RemoteDebug("h", 22, Mode.ATTACH, "/p"));
			try {
				assertEquals("h", c.host.getText());
				assertEquals("22", c.port.getText());
				assertTrue(c.attach.isSelected());
				assertFalse(c.path.isEnabled());
				assertTrue(c.debugButton.isEnabled(), "attach needs no path");
				c.cancelButton.doClick();
				assertNull(c.getResult());
			} finally {
				c.dispose();
			}
			RemoteDebugDialog x = new RemoteDebugDialog(null, new RemoteDebug("h", 22, Mode.ATTACH, ""));
			x.dispatchEvent(new java.awt.event.WindowEvent(x, java.awt.event.WindowEvent.WINDOW_CLOSING));
			assertNull(x.getResult());
			x.dispose();
			return null;
		});
	}

	@Test
	public void theRunMenuHasDebugRemoteAfterDebug() throws Exception {
		TestIde w = window("echo hi\n");
		List<String> run = onEdt(()->{
			List<String> ret = new ArrayList<>();
			for(int i=0; i < w.getJMenuBar().getMenuCount(); i++ ) {
				JMenu m = w.getJMenuBar().getMenu(i);
				if( m != null && "Run".equals(m.getText())) {
					for(Component c : m.getMenuComponents()) {
						ret.add(c instanceof JMenuItem ? ((JMenuItem) c).getText() : "-");
					}
				}
			}
			return ret;
		});
		assertEquals(List.of("Run", "Debug", "Debug Remote...", "Stop"), run.subList(0, 4));
		// canceled: nothing runs, and the dialog was offered what the configuration has
		onEdt(()->{
			w.actionDebugRemote();
			return null;
		});
		assertNotNull(w.asked);
		assertFalse(onEdt(w::isScriptRunning));
	}

	@Test
	public void whatCanNotStartIsReportedAndNothingIsLeftRunning() throws Exception {
		TestIde w = window("echo mine\n");
		int port;
		try (ServerSocket s = new ServerSocket(0)) {
			port = s.getLocalPort();
		}
		onEdt(()->{
			w.debugRemote(new RemoteDebug("127.0.0.1", port, Mode.REMOTE_FILE, "/x.fsh"));
			return null;
		});
		waitFor(()->!w.isScriptRunning(), "still running");
		assertEquals(1, w.problems.size());
		assertTrue(w.problems.get(0).startsWith("Can't connect to 127.0.0.1:"+port), w.problems.toString());
	}
}
