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

import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import us.bringardner.fsh.dap.base.AbstractDapRequest;
import us.bringardner.fsh.dap.base.BaseDapResponse;
import us.bringardner.fsh.dap.base.BaseEvent;
import us.bringardner.fsh.dap.client.AsyncDapClient;
import us.bringardner.fsh.dap.client.DapClient;
import us.bringardner.fsh.dap.event.ContinuedEvent;
import us.bringardner.fsh.dap.event.ExitedEvent;
import us.bringardner.fsh.dap.event.InitializedEvent;
import us.bringardner.fsh.dap.event.OutputEvent;
import us.bringardner.fsh.dap.event.StoppedEvent;
import us.bringardner.fsh.dap.event.TerminatedEvent;
import us.bringardner.fsh.dap.request.Attach;
import us.bringardner.fsh.dap.request.ConfigurationDone;
import us.bringardner.fsh.dap.request.Continue;
import us.bringardner.fsh.dap.request.Disconnect;
import us.bringardner.fsh.dap.request.Evaluate;
import us.bringardner.fsh.dap.request.Initialize;
import us.bringardner.fsh.dap.request.Launch;
import us.bringardner.fsh.dap.request.Next;
import us.bringardner.fsh.dap.request.Pause;
import us.bringardner.fsh.dap.request.Scopes;
import us.bringardner.fsh.dap.request.SetBreakpoints;
import us.bringardner.fsh.dap.request.SetVariable;
import us.bringardner.fsh.dap.request.StackTrace;
import us.bringardner.fsh.dap.request.StepIn;
import us.bringardner.fsh.dap.request.StepOut;
import us.bringardner.fsh.dap.request.Terminate;
import us.bringardner.fsh.dap.request.Variables;
import us.bringardner.fsh.dap.response.ContinueResponse;
import us.bringardner.fsh.dap.response.DisconnectResponse;
import us.bringardner.fsh.dap.response.EvaluateResponse;
import us.bringardner.fsh.dap.response.InitializeResponse;
import us.bringardner.fsh.dap.response.NextResponse;
import us.bringardner.fsh.dap.response.PauseResponse;
import us.bringardner.fsh.dap.response.ScopesResponse;
import us.bringardner.fsh.dap.response.SetBreakpointsResponse;
import us.bringardner.fsh.dap.response.SourceResponse;
import us.bringardner.fsh.dap.response.StackTraceResponse;
import us.bringardner.fsh.dap.response.StepInResponse;
import us.bringardner.fsh.dap.response.StepOutResponse;
import us.bringardner.fsh.dap.response.TerminateResponse;
import us.bringardner.fsh.dap.response.VariablesResponse;
import us.bringardner.fsh.dap.type.Capabilities;
import us.bringardner.fsh.dap.type.Scope;
import us.bringardner.fsh.dap.type.Source;
import us.bringardner.fsh.dap.type.SourceBreakpoint;
import us.bringardner.fsh.dap.type.StackFrame;
import us.bringardner.fsh.dap.type.Variable;
import us.bringardner.fsh.debug.Breakpoint;

/**
 * The IDE's side of a debugging session in the Debug Adapter Protocol (DAP), for an adapter that
 * speaks DAP on a socket: parley-fsh-dap's, as {@code fshdb --listen} hosts it. It is a UI client
 * ({@link AsyncDapClient}): the adapter's events arrive when they happen, and a request never
 * blocks the caller of {@link #resume()} and the other controls.
 * <p>
 * A script file there is launched ({@code program}, {@code args}) by an adapter that launches
 * scripts, and one that waits there is attached to; both stop before their first command.
 * A script's text is shown only if the adapter answers DAP's {@code source} request for its path;
 * otherwise it is debugged without its text being shown, and {@link Started#getNote()} says so.
 * Values come as display text (a string in quotes is shown without them).
 */
public final class DapSession implements AdapterSession {

	/** How long connecting may take, in milliseconds. */
	static final int CONNECT_MS = 10000;

	private final Listener listener;
	private final AsyncDapClient client;
	private final ExecutorService events = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "DAP session events");
		t.setDaemon(true);
		return t;
	});

	private final Object lock = new Object();
	// guarded by lock: what setBreakpoints last sent (so the same list isn't sent again)
	private String sentSignature = "";
	private String name = "script.fsh";
	private volatile boolean started;
	private volatile boolean finished;
	private volatile boolean paused;
	private volatile boolean terminating;
	private volatile boolean attached;
	// the adapter has data breakpoints (the IDE's watchpoints)
	private volatile boolean canWatch;
	// what was last sent (so a call that changes nothing sends nothing)
	private String sentWatchSignature = "";
	private volatile boolean canTerminate;
	private volatile boolean canRestart;
	private volatile boolean canSetExpression;
	private volatile long thread = 1;
	private volatile Integer exitCode;
	// while stopped: the top frame, and the scope setVariable changes
	private volatile Long topFrame;
	private volatile Long variablesReference;
	// set while start waits for the stop before the first command (it is the answer, not an event for the listener)
	private volatile CompletableFuture<StoppedEvent> entryStop;
	private final CompletableFuture<Void> initialized = new CompletableFuture<>();

	private DapSession(Listener listener, Socket socket) throws IOException {
		this.listener = listener;
		this.client = new AsyncDapClient(new DapClient(socket), new AsyncDapClient.Listener() {
			@Override
			public void event(BaseEvent event) {
				onEvent(event);
			}

			@Override
			public void closed(Throwable cause) {
				if( !finished ) {
					// (asked to end the script: a connection that closes without saying so is the end, not a failure)
					post(() -> finish(exitCode == null ? -1 : exitCode, terminating, terminating ? null : new IOException("The adapter's connection ended")));
				}
			}
		});
	}

	private void post(Runnable r) {
		try {
			events.execute(r);
		} catch (RuntimeException e) {
			// closed
		}
	}

	/** A session with a DAP adapter listening on host:port (10 seconds at most to connect). */
	public static DapSession connect(String host, int port, Listener listener) throws IOException {
		Socket s = new Socket();
		try {
			s.connect(new java.net.InetSocketAddress(host, port), CONNECT_MS);
			return new DapSession(listener, s);
		} catch (IOException | RuntimeException e) {
			s.close();
			throw e;
		}
	}

	private static <T> T get(CompletableFuture<T> f) throws Exception {
		try {
			return f.get(30, TimeUnit.SECONDS);
		} catch (java.util.concurrent.ExecutionException e) {
			Throwable c = e.getCause();
			throw c instanceof Exception ? (Exception) c : e;
		}
	}

	/** Sends the request and waits for its answer (an error response is an exception). */
	private <T extends BaseDapResponse> T call(AbstractDapRequest request, Class<T> type) throws Exception {
		return get(client.request(request, type));
	}

	/** Sends the request; the future completes when it is answered. */
	private <T extends BaseDapResponse> CompletableFuture<Void> send(AbstractDapRequest request, Class<T> type) {
		return client.request(request, type).thenApply(r -> null);
	}

	// ---- starting

	@Override
	public Started start(RemoteDebug how, String code, String scriptName, List<String> arguments, Collection<Breakpoint> breakpoints) throws Exception {
		return start(how, code, scriptName, arguments, "", breakpoints);
	}

	@Override
	public Started start(RemoteDebug how, String code, String scriptName, List<String> arguments, String workingDirectory,
			Collection<Breakpoint> breakpoints) throws Exception {
		if( started ) {
			throw new IllegalStateException("Already started");
		}
		started = true;
		Initialize init = new Initialize();
		init.setClientID("fshstudio");
		init.setClientName("Fsh Studio");
		init.setAdapterID("fsh");
		init.setLinesStartAt1(true);
		init.setColumnsStartAt1(true);
		init.setPathFormat("path");
		Capabilities caps = call(init, InitializeResponse.class).getCapabilities();
		canTerminate = caps != null && Boolean.TRUE.equals(caps.getSupportsTerminateRequest());
		canRestart = caps != null && Boolean.TRUE.equals(caps.getSupportsRestartRequest());
		canWatch = caps != null && Boolean.TRUE.equals(caps.getSupportsDataBreakpoints());
		canSetExpression = caps != null && Boolean.TRUE.equals(caps.getSupportsSetExpression());
		Map<String,Object> args = new LinkedHashMap<>();
		if( how.getMode() == RemoteDebug.Mode.ATTACH ) {
			attached = true;
		} else {
			name = how.getPath();
			args.put("program", name);
			args.put("args", arguments == null ? List.of() : arguments);
			if( workingDirectory != null && !workingDirectory.isBlank() ) {
				args.put("cwd", workingDirectory.trim());
			}
		}
		// a script there stops before its first command
		args.put("stopOnEntry", true);
		entryStop = new CompletableFuture<>();
		if( attached ) {
			Attach request = new Attach();
			request.setAdditionalProperties(args);
			call(request, us.bringardner.fsh.dap.response.AttachResponse.class);
		} else {
			Launch request = new Launch();
			request.setAdditionalProperties(args);
			call(request, us.bringardner.fsh.dap.response.LaunchResponse.class);
		}
		// (the adapter says when it takes breakpoints; some say so before they answer the launch)
		initialized.get(30, TimeUnit.SECONDS);
		call(new ConfigurationDone(), us.bringardner.fsh.dap.response.ConfigurationDoneResponse.class);
		StoppedEvent stop;
		try {
			stop = entryStop.get(30, TimeUnit.SECONDS);
		} catch (java.util.concurrent.TimeoutException e) {
			throw new IOException("The adapter at "+how.where()+" didn't stop the script before its first command");
		} finally {
			entryStop = null;
		}
		if( stop.getThreadId() != null ) {
			thread = stop.getThreadId();
		}
		StackFrame top = top();
		if( attached && top.getSource() != null && top.getSource().getPath() != null ) {
			name = top.getSource().getPath();
		}
		Map<String,Object> vars = readVariables(top);
		String text = null;
		String note = null;
		try {
			us.bringardner.fsh.dap.request.Source request = new us.bringardner.fsh.dap.request.Source();
			Source source = new Source();
			source.setPath(name);
			request.setSource(source);
			request.setSourceReference(0);
			text = call(request, SourceResponse.class).getContent();
		} catch (Exception e) {
			note = "The adapter at "+how.where()+" doesn't give a script's text over DAP: "+name
					+" is being debugged, but what the editor shows is its own script";
		}
		paused = true;
		return new Started(name, text, (int) top.getLine()-1, vars, note);
	}

	@Override
	public boolean canRestart() {
		return canRestart && started && !finished;
	}

	@Override
	public CompletableFuture<Void> restart() {
		if( !canRestart() ) {
			return CompletableFuture.failedFuture(new IllegalStateException("The script can't be restarted"));
		}
		paused = false;
		topFrame = null;
		variablesReference = null;
		// (the stop before its first command arrives as an event, as any stop does)
		return send(new us.bringardner.fsh.dap.request.Restart(), us.bringardner.fsh.dap.response.RestartResponse.class);
	}

	// ---- breakpoints

	@Override
	public void syncBreakpoints(Collection<Breakpoint> breakpoints) throws Exception {
		List<Breakpoint> wanted = new ArrayList<>();
		List<SourceBreakpoint> send = new ArrayList<>();
		StringBuilder sig = new StringBuilder();
		for(Breakpoint bp : breakpoints) {
			if( bp.isEnabled(false) && bp.getLine() >= 0 ) {
				SourceBreakpoint s = new SourceBreakpoint();
				s.setLine(bp.getLine()+1);
				if( bp.isConditional() && bp.getCondition() != null && !bp.getCondition().isBlank()) {
					s.setCondition(bp.getCondition());
				}
				if( bp.isHitCount() && bp.getHitCount() > 0 ) {
					// (a whole number)
					s.setHitCondition(String.valueOf(bp.getHitCount()));
				}
				if( bp.hasLogMessage() ) {
					s.setLogMessage(bp.getLogMessage());
				}
				wanted.add(bp);
				send.add(s);
				sig.append(bp.getId()).append('|').append(s.getLine()).append('|').append(s.getCondition()).append('|').append(s.getHitCondition())
						.append('|').append(s.getLogMessage()).append('\n');
			}
		}
		synchronized (lock) {
			if( sig.toString().equals(sentSignature)) {
				return;
			}
			sentSignature = sig.toString();
		}
		SetBreakpoints request = new SetBreakpoints();
		Source source = new Source();
		source.setPath(name);
		request.setSource(source);
		request.setBreakpoints(send);
		SetBreakpointsResponse r = call(request, SetBreakpointsResponse.class);
		List<us.bringardner.fsh.dap.type.Breakpoint> placed = r == null ? null : r.getBreakpoints();
		for(int i=0; placed != null && i < placed.size() && i < wanted.size(); i++) {
			us.bringardner.fsh.dap.type.Breakpoint p = placed.get(i);
			Breakpoint bp = wanted.get(i);
			boolean ok = p.isVerified();
			int line = p.getLine() == null ? -1 : (int) (long) p.getLine()-1;
			String message = p.getMessage();
			post(() -> listener.breakpoint(bp, ok ? "verified" : "rejected", line, message));
		}
	}

	@Override
	public void syncWatchpoints(Collection<us.bringardner.fsh.debug.Watchpoint> watchpoints) throws Exception {
		if( !canWatch ) {
			return;
		}
		List<us.bringardner.fsh.dap.type.DataBreakpoint> send = new ArrayList<>();
		StringBuilder sig = new StringBuilder();
		for(us.bringardner.fsh.debug.Watchpoint wp : watchpoints) {
			if( !wp.isEnabled() || (!wp.isRead() && !wp.isWrite()) ) {
				continue;
			}
			us.bringardner.fsh.dap.type.DataBreakpoint d = new us.bringardner.fsh.dap.type.DataBreakpoint();
			d.setDataId(wp.getVariable());
			d.setAccessType(wp.isRead() && wp.isWrite() ? "readWrite" : wp.isRead() ? "read" : "write");
			send.add(d);
			sig.append(d.getDataId()).append('|').append(d.getAccessType()).append('\n');
		}
		synchronized (lock) {
			if( sig.toString().equals(sentWatchSignature) ) {
				return;
			}
			sentWatchSignature = sig.toString();
		}
		us.bringardner.fsh.dap.request.SetDataBreakpoints request = new us.bringardner.fsh.dap.request.SetDataBreakpoints();
		request.setBreakpoints(send);
		us.bringardner.fsh.dap.response.SetDataBreakpointsResponse r = call(request, us.bringardner.fsh.dap.response.SetDataBreakpointsResponse.class);
		List<us.bringardner.fsh.dap.type.Breakpoint> placed = r == null ? null : r.getBreakpoints();
		for(int i=0; placed != null && i < placed.size() && i < send.size(); i++) {
			us.bringardner.fsh.dap.type.Breakpoint p = placed.get(i);
			if( !p.isVerified() ) {
				String variable = send.get(i).getDataId();
				String message = p.getMessage();
				post(() -> listener.watchpointRejected(variable, message));
			}
		}
	}

	// ---- control

	@Override
	public CompletableFuture<Void> resume() {
		paused = false;
		Continue request = new Continue();
		request.setThreadId(thread);
		return send(request, ContinueResponse.class);
	}

	@Override
	public CompletableFuture<Void> stepOver() {
		paused = false;
		Next request = new Next();
		request.setThreadId(thread);
		return send(request, NextResponse.class);
	}

	@Override
	public CompletableFuture<Void> stepInto() {
		paused = false;
		StepIn request = new StepIn();
		request.setThreadId(thread);
		return send(request, StepInResponse.class);
	}

	@Override
	public CompletableFuture<Void> stepOut() {
		paused = false;
		StepOut request = new StepOut();
		request.setThreadId(thread);
		return send(request, StepOutResponse.class);
	}

	@Override
	public CompletableFuture<Void> suspend() {
		Pause request = new Pause();
		request.setThreadId(thread);
		return send(request, PauseResponse.class);
	}

	@Override
	public CompletableFuture<Void> terminate() {
		terminating = true;
		if( canTerminate ) {
			return send(new Terminate(), TerminateResponse.class);
		}
		Disconnect request = new Disconnect();
		request.setTerminateDebuggee(true);
		return send(request, DisconnectResponse.class);
	}

	@Override
	public boolean isPaused() {
		return paused;
	}

	@Override
	public Map<String,Object> setVariable(String variable, String value) throws Exception {
		Long scope = variablesReference;
		if( !paused || scope == null ) {
			throw new IllegalStateException("The script isn't stopped");
		}
		SetVariable request = new SetVariable();
		request.setVariablesReference(scope);
		request.setArgName(variable);
		request.setValue(value);
		call(request, us.bringardner.fsh.dap.response.SetVariableResponse.class);
		return readVariables(top());
	}

	@Override
	public boolean canSetExpression() {
		return canSetExpression;
	}

	@Override
	public Map<String,Object> setExpression(String expression, String value) throws Exception {
		if( !paused || topFrame == null ) {
			throw new IllegalStateException("The script isn't stopped");
		}
		if( !canSetExpression ) {
			throw new UnsupportedOperationException("This adapter can't set a variable by name");
		}
		us.bringardner.fsh.dap.request.SetExpression request = new us.bringardner.fsh.dap.request.SetExpression();
		request.setExpression(expression);
		request.setValue(value);
		request.setFrameId(topFrame);
		call(request, us.bringardner.fsh.dap.response.SetExpressionResponse.class);
		return readVariables(top());
	}

	@Override
	public String evaluate(String expression) throws Exception {
		if( !paused ) {
			throw new IllegalStateException("The script isn't stopped");
		}
		Evaluate request = new Evaluate();
		request.setExpression(expression);
		request.setFrameId(topFrame);
		request.setContext("repl");
		return unquote(call(request, EvaluateResponse.class).getResult());
	}

	// ---- events (the reader's thread hands them on to the session's)

	private void onEvent(BaseEvent event) {
		if( event instanceof InitializedEvent ) {
			initialized.complete(null);
		} else if( event instanceof StoppedEvent ) {
			StoppedEvent stop = (StoppedEvent) event;
			post(() -> onStopped(stop));
		} else if( event instanceof ContinuedEvent ) {
			paused = false;
		} else if( event instanceof OutputEvent ) {
			OutputEvent out = (OutputEvent) event;
			String category = out.getCategory() == null ? "stdout" : out.getCategory();
			if( out.getOutput() != null && (category.equals("stdout") || category.equals("stderr") || category.equals("console"))) {
				post(() -> listener.output(category, out.getOutput()));
			}
		} else if( event instanceof ExitedEvent ) {
			exitCode = (int) ((ExitedEvent) event).getExitCode();
		} else if( event instanceof TerminatedEvent ) {
			post(() -> finish(exitCode == null ? -1 : exitCode, terminating, null));
		}
	}

	private void onStopped(StoppedEvent body) {
		CompletableFuture<StoppedEvent> entry = entryStop;
		if( entry != null && !entry.isDone()) {
			entry.complete(body);
			return;
		}
		if( body.getThreadId() != null ) {
			thread = body.getThreadId();
		}
		int line;
		Map<String,Object> vars;
		StackFrame top;
		try {
			top = top();
			line = (int) top.getLine()-1;
			vars = readVariables(top);
		} catch (Exception e) {
			if( !finished ) {
				finish(-1, false, e);
			}
			return;
		}
		paused = true;
		if( "data breakpoint".equals(body.getReason()) && body.getDescription() != null ) {
			listener.watchpointHit(body.getDescription());
		}
		String reason = body.getReason() == null ? "pause" : body.getReason();
		// (a frame that covers part of its line: the one statement Step Into stopped at; columns start at 1, as init asked)
		Long endColumn = top.getEndColumn();
		if( endColumn != null && top.getColumn() >= 1 && endColumn > top.getColumn()
				&& (top.getEndLine() == null || top.getEndLine() == top.getLine()) ) {
			listener.paused(line, (int) top.getColumn()-1, (int) (endColumn-top.getColumn()), reason, vars);
		} else {
			listener.paused(line, reason, vars);
		}
	}

	private StackFrame top() throws Exception {
		StackTrace request = new StackTrace();
		request.setThreadId(thread);
		request.setStartFrame(0L);
		request.setLevels(1L);
		List<StackFrame> frames = call(request, StackTraceResponse.class).getStackFrames();
		if( frames == null || frames.isEmpty()) {
			throw new IOException("The adapter gave no stack for the stopped script");
		}
		topFrame = frames.get(0).getId();
		return frames.get(0);
	}

	/** The variables of the top frame's scopes, except the script's arguments. */
	private Map<String,Object> readVariables(StackFrame top) throws Exception {
		Map<String,Object> vars = new TreeMap<>();
		Long reference = readScopes(top.getId(), false, vars);
		variablesReference = reference;
		return vars;
	}

	/**
	 * Reads the variables of a frame's scopes into vars.
	 * @param withArguments whether a scope of arguments is read too
	 * @return the scope setVariable changes: the one named variables or locals, or else the first
	 */
	private Long readScopes(long frameId, boolean withArguments, Map<String,Object> vars) throws Exception {
		Scopes request = new Scopes();
		request.setFrameId(frameId);
		List<Scope> scopes = call(request, ScopesResponse.class).getScopes();
		Long first = null;
		Long named = null;
		for(Scope s : scopes == null ? List.<Scope>of() : scopes) {
			String n = s.getName() == null ? "" : s.getName().toLowerCase(java.util.Locale.ROOT);
			boolean arguments = n.equals("arguments");
			if( (arguments && !withArguments) || s.getVariablesReference() <= 0 ) {
				continue;
			}
			if( withArguments && n.equals("shell")) {
				// (a caller's own variables: not fsh's)
				continue;
			}
			if( first == null ) {
				first = s.getVariablesReference();
			}
			if( n.equals("variables") || n.equals("locals")) {
				named = s.getVariablesReference();
			}
			Variables list = new Variables();
			list.setVariablesReference(s.getVariablesReference());
			List<Variable> variables = call(list, VariablesResponse.class).getVariables();
			for(Variable v : variables == null ? List.<Variable>of() : variables) {
				vars.put(v.getName(), unquote(v.getValue()));
			}
		}
		return named != null ? named : first;
	}

	@Override
	public List<CallStack.Frame> frames() throws Exception {
		return stackFrames().stream().map(f -> new CallStack.Frame(f.getName() == null ? "" : f.getName(), (int) f.getLine()-1,
				f.getSource() == null || f.getSource().getPath() == null || f.getSource().getPath().equals(name) ? null : f.getSource().getPath()))
				.collect(java.util.stream.Collectors.toList());
	}

	@Override
	public Map<String,Object> frameVariables(int index) throws Exception {
		List<StackFrame> frames = stackFrames();
		if( index < 0 || index >= frames.size()) {
			throw new IllegalArgumentException("No frame "+index);
		}
		Map<String,Object> vars = new TreeMap<>();
		readScopes(frames.get(index).getId(), true, vars);
		return vars;
	}

	private List<StackFrame> stackFrames() throws Exception {
		if( !paused ) {
			throw new IllegalStateException("The script isn't stopped");
		}
		StackTrace request = new StackTrace();
		request.setThreadId(thread);
		List<StackFrame> frames = call(request, StackTraceResponse.class).getStackFrames();
		if( frames == null || frames.isEmpty()) {
			throw new IOException("The adapter gave no stack for the stopped script");
		}
		return frames;
	}

	/** A value as DAP shows it, without the quotes (and escapes) adapters put round a string. */
	static String unquote(String text) {
		if( text == null ) {
			return "";
		}
		if( text.length() < 2 || text.charAt(0) != '"' || text.charAt(text.length()-1) != '"') {
			return text;
		}
		StringBuilder b = new StringBuilder();
		for(int i=1; i < text.length()-1; i++) {
			char c = text.charAt(i);
			if( c == '\\' && i+1 < text.length()-1 ) {
				char n = text.charAt(++i);
				switch(n) {
				case 'n': b.append('\n'); break;
				case 'r': b.append('\r'); break;
				case 't': b.append('\t'); break;
				default: b.append(n);
				}
			} else {
				b.append(c);
			}
		}
		return b.toString();
	}

	private void finish(int code, boolean killed, Exception error) {
		synchronized (lock) {
			if( finished ) {
				return;
			}
			finished = true;
		}
		paused = false;
		listener.finished(code, killed, error);
	}

	/**
	 * Ends the session. If the script hasn't ended the adapter is told first (disconnect: a
	 * script the session attached to runs on, one it started is ended), and the connection is
	 * closed once the adapter has answered (a second at most), not by this call.
	 */
	@Override
	public void close() {
		boolean tell;
		synchronized (lock) {
			tell = started && !finished && client.isOpen();
			finished = true;
		}
		if( !tell ) {
			closeNow();
			return;
		}
		CompletableFuture<Void> told;
		try {
			Disconnect request = new Disconnect();
			request.setTerminateDebuggee(!attached);
			told = send(request, DisconnectResponse.class);
		} catch (RuntimeException e) {
			closeNow();
			return;
		}
		told.orTimeout(1, TimeUnit.SECONDS).whenComplete((r, e) -> closeNow());
	}

	private void closeNow() {
		events.shutdownNow();
		try {
			client.close();
		} catch (IOException e) {
			// closing
		}
	}
}
