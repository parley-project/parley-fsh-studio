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
package us.bringardner.fsh.studio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import us.bringardner.fsh.dap.request.Launch;
import us.bringardner.fsh.dap.server.DapConnection2;
import us.bringardner.fsh.dap.server.DapProcessor;
import us.bringardner.fsh.dap.server.DapServer;
import us.bringardner.fsh.dap.server.Debuggee;
import us.bringardner.fsh.dap.server.DebuggeeHost;
import us.bringardner.fsh.dap.server.LaunchSettings;
import us.bringardner.fsh.debug.Breakpoint;
import us.bringardner.fsh.studio.core.RemoteDebug.Mode;

/**
 * {@link DapSession} against parley-fsh-dap's adapter as {@code fshdb --listen} hosts it (a
 * {@link Debuggee} in a {@link DebuggeeHost} on a loopback socket): the IDE attaches to a script
 * that waits for it.
 */
public class TestDapSession {

	private static final String SCRIPT = "x=1\nfor i in 1 2 3\ndo\n  x=$((x+i))\ndone\nname=\"a b\"\necho \"x is $x [$name] $1\"\nexit 3\n";

	@TempDir
	Path dir;

	private final BlockingQueue<String> log = new LinkedBlockingQueue<>();
	private final BlockingQueue<Map<String,Object>> variables = new LinkedBlockingQueue<>();
	private final StringBuilder output = new StringBuilder();
	private final ByteArrayOutputStream console = new ByteArrayOutputStream();
	private AdapterSession session;
	private DebuggeeHost host;
	private Debuggee debuggee;
	private Path script;
	// an adapter that launches scripts (what `launch` asks for), for one connection
	private ServerSocket launcher;
	private Thread acceptor;
	private volatile DapProcessor processor;

	private final AdapterSession.Listener listener = new AdapterSession.Listener() {
		@Override
		public void paused(int line, String reason, Map<String,Object> vars) {
			variables.add(vars);
			log.add("paused "+line+" "+reason);
		}

		@Override
		public void paused(int line, int column, int length, String reason, Map<String,Object> vars) {
			log.add("statement "+line+" "+column+" "+length);
			paused(line, reason, vars);
		}

		@Override
		public void output(String category, String text) {
			synchronized (output) {
				output.append(category).append(':').append(text);
			}
		}

		@Override
		public void breakpoint(Breakpoint bp, String status, int line, String message) {
			log.add("breakpoint "+status+" "+line);
		}

		@Override
		public void watchpointHit(String description) {
			log.add("watchpoint "+description);
		}

		@Override
		public void watchpointRejected(String variable, String message) {
			log.add("watchpoint rejected "+variable);
		}

		@Override
		public void finished(int exitCode, boolean killed, Exception error) {
			log.add("finished "+exitCode+(killed ? " killed" : "")+(error == null ? "" : " "+error));
		}
	};

	/** Closes the session, then the host and the script. */
	@AfterEach
	public void close() throws Exception {
		if( session != null ) {
			session.close();
		}
		if( host != null ) {
			host.close();
		}
		if( debuggee != null ) {
			debuggee.close();
		}
		if( launcher != null ) {
			launcher.close();
		}
		if( acceptor != null ) {
			acceptor.join(10000);
		}
		DapProcessor p = processor;
		if( p != null ) {
			p.join(10000);
			p.getConnection().close();
		}
	}

	/** An adapter that launches scripts, on a free loopback port, and the script it will be asked to run. */
	private RemoteDebug launching(String text) throws Exception {
		script = dir.resolve("demo.fsh");
		Files.write(script, text.getBytes(StandardCharsets.UTF_8));
		launcher = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
		acceptor = new Thread(() -> {
			try {
				Socket accepted = launcher.accept();
				DapProcessor p = new DapProcessor();
				p.setServer(new DapServer());
				p.setConnection(new DapConnection2(accepted));
				p.start();
				processor = p;
			} catch (Exception e) {
				// (closed before anything connected)
			}
		}, "test adapter acceptor");
		acceptor.start();
		return new RemoteDebug("127.0.0.1", launcher.getLocalPort(), Mode.REMOTE_FILE, script.toString());
	}

	/** The script, hosted and waiting for a debugger on a free loopback port. */
	private RemoteDebug host(String text, String... args) throws Exception {
		script = dir.resolve("demo.fsh");
		Files.write(script, text.getBytes(StandardCharsets.UTF_8));
		Launch launch = new Launch();
		launch.setAdditionalProperties(Map.of("program", script.toString(), "args", List.of(args)));
		PrintStream out = new PrintStream(console, true, StandardCharsets.UTF_8);
		debuggee = new Debuggee(LaunchSettings.from(launch), null, out, out);
		host = new DebuggeeHost(debuggee);
		host.listen(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
		return new RemoteDebug("127.0.0.1", host.getPort(), Mode.ATTACH, "");
	}

	/** The next thing that isn't a breakpoint report. */
	private String next() throws Exception {
		for(;;) {
			String s = log.poll(20, TimeUnit.SECONDS);
			assertNotNull(s, "nothing happened");
			if( !s.startsWith("breakpoint ")) {
				return s;
			}
		}
	}

	private static Breakpoint breakpoint(int line) {
		Breakpoint bp = new Breakpoint();
		bp.setLine(line);
		bp.reset();
		return bp;
	}

	private String output() {
		synchronized (output) {
			return output.toString();
		}
	}

	@Test
	public void attachesToAScriptThatWaitsAndRunsItToItsEnd() throws Exception {
		RemoteDebug how = host(SCRIPT, "arg");
		session = how.connect(listener);
		assertTrue(session instanceof DapSession);
		AdapterSession.Started started = session.start(how, "", "", List.of(), List.of());

		// stopped before its first command, with its text and where it is
		assertTrue(started.isStopped());
		assertEquals(0, started.getLine());
		assertEquals(SCRIPT, started.getText());
		assertEquals(script.toString(), started.getPath());
		assertNull(started.getNote());
		assertTrue(session.isPaused());

		// (the IDE sets its breakpoints once the script is stopped, as it does for any script there)
		session.syncBreakpoints(List.of(breakpoint(6)));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 6 breakpoint", next());
		Map<String,Object> vars = variables.poll();
		// values as the IDE shows them: no quotes round a string
		assertEquals("7", vars.get("x"));
		assertEquals("a b", vars.get("name"));
		assertEquals("8", session.evaluate("$((x+1))"));
		assertEquals("100", session.setVariable("x", "100").get("x"));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 3", next());
		assertTrue(output().contains("x is 100 [a b] arg"), output());
	}

	@Test
	public void aScriptTheAdapterLaunchedIsRestartedFromItsFirstCommandWithItsBreakpoints() throws Exception {
		RemoteDebug how = launching("x=1\nx=2\necho $x\n");
		session = how.connect(listener);
		assertFalse(session.canRestart(), "not before it started");
		session.start(how, "", "", List.of(), List.of());
		assertTrue(session.canRestart());
		session.syncBreakpoints(List.of(breakpoint(1)));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 1 breakpoint", next());
		variables.clear();

		session.restart().get(10, TimeUnit.SECONDS);
		assertEquals("paused 0 entry", next());
		assertFalse(variables.poll().containsKey("x"), "nothing has run before the first command");
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 1 breakpoint", next());
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
	}

	@Test
	public void aLaunchedScriptStartsInTheWorkingDirectoryItWasGiven() throws Exception {
		RemoteDebug how = launching("pwd\n");
		Path work = Files.createDirectory(dir.resolve("work"));
		session = how.connect(listener);
		session.start(how, "", "", List.of(), work.toString(), List.of());
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
		assertTrue(output().contains(work.toString()), output());
	}

	@Test
	public void stepIntoTellsWhereTheStatementIsWhenTheLineHasSeveral() throws Exception {
		RemoteDebug how = launching("x=1; y=2; z=3\necho $x\n");
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		// (the entry: the whole line)
		session.stepInto().get(10, TimeUnit.SECONDS);
		// y=2 is 5 characters in and 3 long (lines count from 0)
		assertEquals("statement 0 5 3", next());
		assertEquals("paused 0 step", next());
	}

	@Test
	public void aVariableIsSetByNameWhileTheScriptIsStopped() throws Exception {
		RemoteDebug how = launching("x=1\ny=2\necho $x $y $z\n");
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		assertTrue(session.canSetExpression());
		session.stepOver().get(10, TimeUnit.SECONDS);
		assertEquals("paused 1 step", next());
		// x is set (a number stays one), z is made
		Map<String,Object> now = session.setExpression("x", "5");
		assertEquals("5", String.valueOf(now.get("x")));
		now = session.setExpression("z", "hello");
		assertEquals("hello", String.valueOf(now.get("z")));
		IllegalArgumentException wrong = null;
		try {
			session.setExpression("1bad", "x");
		} catch (Exception e) {
			assertTrue(e.getMessage().contains("1bad"), e.getMessage());
			wrong = new IllegalArgumentException();
		}
		assertNotNull(wrong, "a name that isn't a variable is refused");
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
		assertTrue(output().contains("console:5 2 hello") || output().contains("stdout:5 2 hello"), output());
	}

	@Test
	public void aLogPointSaysItsMessageAndTheScriptGoesOn() throws Exception {
		RemoteDebug how = launching("x=1\nx=2\necho $x\n");
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		Breakpoint bp = breakpoint(2);
		bp.setLogMessage("x is $x");
		session.syncBreakpoints(List.of(bp));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
		assertTrue(output().contains("console:x is 2\n"), output());
	}

	@Test
	public void aWatchpointStopsTheScriptWhenItWritesTheVariable() throws Exception {
		RemoteDebug how = launching("x=1\ny=5\nx=2\necho $x\n");
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		us.bringardner.fsh.debug.Watchpoint wp = new us.bringardner.fsh.debug.Watchpoint("x", false, true);
		session.syncWatchpoints(List.of(wp));
		session.resume().get(10, TimeUnit.SECONDS);
		String hit = next();
		assertTrue(hit.startsWith("watchpoint x written"), hit);
		assertTrue(next().endsWith(" data breakpoint"));
		session.resume().get(10, TimeUnit.SECONDS);
		assertTrue(next().startsWith("watchpoint x written"));
		assertTrue(next().endsWith(" data breakpoint"));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
	}

	@Test
	public void aWatchpointThatIsOffOrChangedIsSentAsSuch() throws Exception {
		RemoteDebug how = launching("x=1\nx=2\necho $x\n");
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		us.bringardner.fsh.debug.Watchpoint wp = new us.bringardner.fsh.debug.Watchpoint("x", false, true);
		wp.setEnabled(false);
		session.syncWatchpoints(List.of(wp));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
	}

	@Test
	public void aScriptThatWaitsForADebuggerIsRestartedFromItsFirstCommandWithItsBreakpoints() throws Exception {
		RemoteDebug how = host(SCRIPT, "arg");
		session = how.connect(listener);
		assertFalse(session.canRestart(), "not before it started");
		session.start(how, "", "", List.of(), List.of());
		assertTrue(session.canRestart());
		session.syncBreakpoints(List.of(breakpoint(6)));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 6 breakpoint", next());
		variables.clear();

		session.restart().get(10, TimeUnit.SECONDS);
		assertEquals("paused 0 entry", next());
		assertTrue(session.canRestart());
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 6 breakpoint", next());
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 3", next());
	}

	@Test
	public void stepsOverTheLinesOneByOne() throws Exception {
		RemoteDebug how = host(SCRIPT, "arg");
		session = how.connect(listener);
		AdapterSession.Started started = session.start(how, "", "", List.of(), List.of());
		assertEquals(0, started.getLine());
		session.stepOver().get(10, TimeUnit.SECONDS);
		assertEquals("paused 1 step", next());
		assertEquals("1", variables.poll().get("x"));
		session.terminate().get(10, TimeUnit.SECONDS);
		assertTrue(next().startsWith("finished"));
		assertFalse(session.isPaused());
	}

	private static final String NESTED = "inner() {\n  local i=2\n  echo in $i\n}\nouter() {\n  local o=1\n  inner a\n}\nn=5\nouter p q\necho done\n";

	@Test
	public void theCallStackAndACallersVariables() throws Exception {
		RemoteDebug how = host(NESTED);
		session = how.connect(listener);
		session.start(how, "", "", List.of(), List.of());
		session.syncBreakpoints(List.of(breakpoint(2)));
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("paused 2 breakpoint", next());
		assertEquals("2", variables.poll().get("i"));

		List<CallStack.Frame> frames = session.frames();
		assertEquals(List.of("inner", "outer", "main"), frames.stream().map(CallStack.Frame::getName).collect(java.util.stream.Collectors.toList()));
		// (a caller is at the line of its call)
		assertEquals(List.of(2, 6, 9), frames.stream().map(CallStack.Frame::getLine).collect(java.util.stream.Collectors.toList()));

		Map<String,Object> outer = session.frameVariables(1);
		assertEquals("1", outer.get("o"));
		assertEquals("p", outer.get("1"));
		assertEquals("q", outer.get("2"));
		assertFalse(outer.containsKey("i"), "the call's own locals only: "+outer);
		assertFalse(outer.containsKey("n"), outer.toString());
		Map<String,Object> main = session.frameVariables(2);
		assertEquals("5", main.get("n"));
		assertFalse(main.containsKey("o"), main.toString());
		assertThrows(IllegalArgumentException.class, () -> session.frameVariables(3));

		// not while it runs
		session.resume().get(10, TimeUnit.SECONDS);
		assertEquals("finished 0", next());
	}
}
