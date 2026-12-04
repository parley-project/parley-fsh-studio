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

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import us.bringardner.fsh.Console;
import us.bringardner.fsh.DebugContext;
import us.bringardner.fsh.ShellContext;
import us.bringardner.fsh.syntax.Ast;

/** {@link CallStack}: the frames of a script stopped inside functions, and what a caller's frame holds. */
public class TestCallStack {

	private static final class Look {
		List<CallStack.Frame> frames;
		Map<String,Object> f;
		Map<String,Object> script;
	}

	private static Look look(String script) throws Exception {
		Look ret = new Look();
		Console c = new Console();
		c.setDebugContext(new DebugContext() {
			@Override
			public synchronized void before(Ast.Node node, String source, ShellContext ctx) {
				if( node.text(source).trim().equals("echo mark") && ret.frames == null ) {
					ret.frames = CallStack.of(ctx, 6);
					ret.f = CallStack.variablesOf(ctx, 1);
					ret.script = CallStack.variablesOf(ctx, 2);
				}
			}
		});
		c.executeScript(script);
		assertNotNull(ret.frames, "echo mark was not reached");
		return ret;
	}

	@Test
	public void theFramesAndACallersVariables() throws Exception {
		Look look = look("n=global\nf() {\n  local n=outer\n  g one two\n}\ng() {\n  local n=inner\n  echo mark\n}\nf x y\n");
		assertEquals(List.of("g", "f", "main"), look.frames.stream().map(CallStack.Frame::getName).collect(Collectors.toList()));
		// the stop is at the editor's line; a caller is at the line of its call (fsh counts from 1)
		assertEquals(6, look.frames.get(0).getLine());
		assertEquals(3, look.frames.get(1).getLine());
		assertEquals(9, look.frames.get(2).getLine());
		// f's own n, and its arguments by number
		assertEquals("outer", look.f.get("n"));
		assertEquals("x", look.f.get("1"));
		assertEquals("y", look.f.get("2"));
		assertFalse(look.f.containsValue("inner"), look.f.toString());
		// the script's: outside every function
		assertEquals("global", look.script.get("n"));
	}
}
