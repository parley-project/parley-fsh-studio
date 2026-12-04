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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import us.bringardner.fsh.ShellContext;

/**
 * The call stack of a stopped script as the IDE shows it: the frames, innermost first (the
 * functions and sourced files that are running, then the script), and the variables of a frame
 * that is a caller. This builds both from a {@link ShellContext}; a {@link DapSession} gets them
 * from the adapter, which builds them the same way.
 */
public final class CallStack {

	/** One frame of the call stack. */
	public static final class Frame {
		private final String name;
		private final int line;
		private final String path;

		/**
		 * @param name the function, or "main" for the script
		 * @param line the editor's line (0-based) the frame is at, or -1 if that isn't known
		 * @param path the file the frame's line is in, or null for the script's own
		 */
		public Frame(String name, int line, String path) {
			this.name = name;
			this.line = line;
			this.path = path;
		}

		public String getName() {
			return name;
		}

		public int getLine() {
			return line;
		}

		public String getPath() {
			return path;
		}

		@Override
		public String toString() {
			return name+(line >= 0 ? ":"+(line+1) : "");
		}
	}

	private CallStack() {
	}

	/**
	 * The frames of a script stopped at a line.
	 *
	 * @param topLine the editor's line (0-based) the script stopped at
	 */
	public static List<Frame> of(ShellContext ctx, int topLine) {
		List<String[]> calls = new ArrayList<>(ctx.callFrames);
		int count = calls.size();
		List<Frame> ret = new ArrayList<>();
		for(int idx=0; idx <= count; idx++) {
			String name = idx < count ? calls.get(count-1-idx)[0] : "main";
			String file = idx < count ? calls.get(count-1-idx)[1] : null;
			// (a caller is at the line of its call; fsh counts those from 1)
			int line = idx == 0 ? topLine : callLine(calls.get(count-idx)[2])-1;
			ret.add(new Frame(name, line, file == null || file.isEmpty() || file.equals("main") ? null : file));
		}
		return ret;
	}

	private static int callLine(String text) {
		try {
			return Math.max(1, Integer.parseInt(text.trim()));
		} catch (RuntimeException e) {
			return 1;
		}
	}

	/**
	 * The variables of a caller's frame: a function's own locals and its arguments (named 1, 2
	 * ...), or for the script and a sourced file the variables outside every function.
	 *
	 * @param index the frame's place in {@link #of}, 1 or more
	 */
	public static Map<String,Object> variablesOf(ShellContext ctx, int index) {
		int count = ctx.callFrames.size();
		if( index > 0 && index < count ) {
			ShellContext.FrameVariables frame = ctx.getFrameVariables().get(count-1-index);
			if( frame.function ) {
				Map<String,Object> ret = new TreeMap<>(frame.locals);
				for(int i=0; i < frame.arguments.size(); i++) {
					ret.put(String.valueOf(i+1), frame.arguments.get(i));
				}
				return ret;
			}
		}
		return ctx.getGlobalVariables();
	}
}
