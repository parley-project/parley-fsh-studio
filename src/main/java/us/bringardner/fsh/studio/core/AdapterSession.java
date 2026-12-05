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

import us.bringardner.fsh.debug.Breakpoint;
import java.io.Closeable;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A debugging session with an adapter, as the IDEs drive it: {@link DapSession} speaks the Debug Adapter Protocol.
 * <p>
 * Lines are the editor's (0-based). The listener is called on a thread of the session's, one
 * call at a time, in the order of events.
 */
public interface AdapterSession extends Closeable {

	interface Listener {
		/**
		 * The script stopped before the statement on line.
		 * @param reason breakpoint, step, pause, exception or entry
		 * @param variables the shell's variables, by name (strings: a value with parts is its
		 *        summary)
		 */
		void paused(int line, String reason, Map<String,Object> variables);

		/** Text the script wrote; category is stdout, stderr or console (the adapter's remarks). */
		void output(String category, String text);

		/**
		 * The adapter placed (or couldn't place) a breakpoint.
		 * @param status verified or rejected
		 * @param line where it is (the editor's line), or -1
		 */
		void breakpoint(Breakpoint bp, String status, int line, String message);

		/**
		 * The script stopped where Step Into reached one statement of a line that has several: the same as
		 * {@link #paused(int, String, Map)}, with where the statement is on the line. By default only the line is told.
		 * @param column the statement's start on the line, 0-based
		 * @param length how many characters it covers
		 */
		default void paused(int line, int column, int length, String reason, Map<String,Object> variables) {
			paused(line, reason, variables);
		}

		/**
		 * A watchpoint stopped the script (told before {@link #paused}).
		 * @param description what happened, such as `count written (value: 5)`
		 */
		default void watchpointHit(String description) {
		}

		/** The adapter couldn't set a watchpoint (the variable's name and why). */
		default void watchpointRejected(String variable, String message) {
		}

		/** The script ended (killed: it was terminated); or the session failed (error). */
		void finished(int exitCode, boolean killed, Exception error);
	}

	/** What a remote session started with. */
	final class Started {
		private final String path;
		private final String text;
		private final int line;
		private final Map<String,Object> variables;
		private final String note;

		public Started(String path, String text, int line, Map<String,Object> variables, String note) {
			this.path = path;
			this.text = text;
			this.line = line;
			this.variables = variables;
			this.note = note;
		}

		/** The script's path where it runs, or null for the editor's script. */
		public String getPath() {
			return path;
		}

		/**
		 * The script's text as the remote machine has it, or null: the editor's script is the
		 * one running, or the adapter couldn't give the text (see {@link #getNote()}).
		 */
		public String getText() {
			return text;
		}

		/**
		 * True if the script is stopped before its first command, waiting for the user (a script
		 * that isn't the editor's: its breakpoints are set once its text is seen). The editor's own
		 * script is sent the editor's breakpoints and runs.
		 */
		public boolean isStopped() {
			return variables != null;
		}

		/** Where it is stopped (the editor's line), when {@link #isStopped()}. */
		public int getLine() {
			return line;
		}

		/** The variables where it is stopped, or null. */
		public Map<String,Object> getVariables() {
			return variables;
		}

		/** Something the user should be told (the text couldn't be read), or null. */
		public String getNote() {
			return note;
		}
	}

	/**
	 * Starts debugging as how says: a script file where the adapter is, or the script that waits
	 * there for a debugger. Both stop before their first command (see {@link Started}).
	 */
	Started start(RemoteDebug how, String code, String scriptName, List<String> arguments, Collection<Breakpoint> breakpoints) throws Exception;

	/**
	 * Starts debugging as {@link #start(RemoteDebug, String, String, List, Collection)} does, a script file
	 * there started in a working directory (a folder on the adapter's machine; blank for the adapter's own).
	 * A script that is already waiting there is not started, so it has no working directory to give.
	 */
	default Started start(RemoteDebug how, String code, String scriptName, List<String> arguments, String workingDirectory,
			Collection<Breakpoint> breakpoints) throws Exception {
		return start(how, code, scriptName, arguments, breakpoints);
	}

	/**
	 * The call stack of the stopped script, innermost first. Call it off the event thread: the adapter is asked.
	 * @throws IllegalStateException if the script isn't stopped
	 */
	List<CallStack.Frame> frames() throws Exception;

	/**
	 * The variables of a caller's frame (a place in {@link #frames()}, 1 or more). They are shown, not changed.
	 * Call it off the event thread.
	 */
	Map<String,Object> frameVariables(int index) throws Exception;

	/**
	 * Makes the adapter's breakpoints the editor's (the enabled ones). Call it when breakpoints
	 * are added, removed, moved or changed.
	 */
	void syncBreakpoints(Collection<Breakpoint> breakpoints) throws Exception;

	/**
	 * Makes the adapter's watchpoints the IDE's (the enabled ones that read or write): the script
	 * stops when it reads or writes the variable. Does nothing if the adapter has no data
	 * breakpoints. Call it with {@link #syncBreakpoints}.
	 */
	default void syncWatchpoints(Collection<us.bringardner.fsh.debug.Watchpoint> watchpoints) throws Exception {
	}

	CompletableFuture<Void> resume();

	CompletableFuture<Void> stepOver();

	CompletableFuture<Void> stepInto();

	CompletableFuture<Void> stepOut();

	/** Stops a running script at its next command. */
	CompletableFuture<Void> suspend();

	/** Ends the script. */
	CompletableFuture<Void> terminate();

	/** True while the script is stopped (the variables can be asked about and changed). */
	boolean isPaused();

	/**
	 * Sets a variable of the stopped script and returns the variables as they are then.
	 * @throws IllegalStateException if the script isn't stopped
	 */
	Map<String,Object> setVariable(String variable, String value) throws Exception;

	/** The value of an expression (such as $x or ${a[1]}) in the stopped script's top frame. */
	String evaluate(String expression) throws Exception;

	/** Whether {@link #setExpression} can be used (the adapter says it can set a variable by name). */
	default boolean canSetExpression() {
		return false;
	}

	/**
	 * Sets a variable, or an element of an array as name[key], while the script is stopped; the variable is made if it isn't set yet.
	 * @param value the new value's text, read as the variable's type (a new variable's is text)
	 * @return the script's variables as they are now
	 * @throws IllegalArgumentException (or an adapter's error) saying why it can't be set
	 */
	default Map<String,Object> setExpression(String expression, String value) throws Exception {
		throw new UnsupportedOperationException("This adapter can't set a variable by name");
	}

	/**
	 * Ends the session. A script a debugger attached to runs on without it; one the session
	 * started is ended by its adapter.
	 */
	/**
	 * True if the adapter can start the script again from its first command (the script is one it
	 * launched; a script that belongs to a host, attached to, can't be).
	 */
	default boolean canRestart() {
		return false;
	}

	/**
	 * Starts the script again from its first command, with the breakpoints the adapter has. The
	 * stop before the first command arrives as {@link Listener#paused}.
	 */
	default CompletableFuture<Void> restart() {
		return CompletableFuture.failedFuture(new UnsupportedOperationException("This adapter can't restart the script"));
	}

	@Override
	void close();
}
