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

import java.util.List;
import java.util.Map;

import us.bringardner.fsh.ShellContext;
import us.bringardner.fsh.debug.DebugVariables;
import us.bringardner.fsh.debug.Watchpoint;

/**
 * Sets a variable of a stopped script by name: {@code name}, or {@code name[key]} for an element of an array or an
 * associative array, as the adapter's {@code setExpression} does for a script on another machine. A variable that isn't set
 * yet is made, with the text as its value; one that is keeps its type (a number stays a number).
 */
public final class VariableExpression {

	private VariableExpression() {
	}

	/**
	 * @param ctx the stopped script's context
	 * @param expression a variable's name, or name[key]
	 * @param text the new value; for an array, an element to a line
	 * @throws IllegalArgumentException saying why it can't be set
	 */
	public static void set(ShellContext ctx, String expression, String text) {
		String t = expression == null ? "" : expression.trim();
		String key = null;
		int open = t.indexOf('[');
		if( open > 0 ) {
			if( !t.endsWith("]") ) {
				throw new IllegalArgumentException("'"+t+"' is not a variable or an element of one.");
			}
			key = t.substring(open+1, t.length()-1).trim();
			if( key.length() >= 2 && (key.charAt(0) == '"' || key.charAt(0) == '\'') && key.charAt(key.length()-1) == key.charAt(0) ) {
				key = key.substring(1, key.length()-1);
			}
			t = t.substring(0, open);
		}
		if( !Watchpoint.isValidName(t) ) {
			throw new IllegalArgumentException("'"+expression+"' is not a variable or an element of one.");
		}
		String name = Watchpoint.normalize(t);
		String value = text == null ? "" : text;
		Object old = ctx.getVariables().get(name);
		if( key == null ) {
			DebugVariables.set(ctx, name, valueFor(name, old, value));
			return;
		}
		if( !(old instanceof List<?>) && !(old instanceof Map<?, ?>) ) {
			throw new IllegalArgumentException(name+" is not an array.");
		}
		// (changed in a copy and put back, as a script's own assignment would)
		Object root = ShellContext.copyValue(old);
		setElement(name, root, key, value);
		DebugVariables.set(ctx, name, root);
	}

	@SuppressWarnings("unchecked")
	private static void setElement(String name, Object root, String key, String text) {
		if( root instanceof List<?> ) {
			List<Object> list = (List<Object>) root;
			int index;
			try {
				index = Integer.parseInt(key);
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("'"+key+"' is not an element number of "+name+".");
			}
			if( index < 0 || index >= list.size() ) {
				throw new IllegalArgumentException("There is no element "+key+" in "+name+".");
			}
			list.set(index, valueFor(name+"["+key+"]", list.get(index), text));
		} else {
			Map<Object, Object> map = (Map<Object, Object>) root;
			if( !map.containsKey(key) ) {
				throw new IllegalArgumentException("There is no element "+key+" in "+name+".");
			}
			map.put(key, valueFor(name+"["+key+"]", map.get(key), text));
		}
	}

	// the value the text says, of the type the old one has; one pair of quotes round a single value is taken off
	private static Object valueFor(String what, Object old, String text) {
		if( old == null ) {
			return unquoted(text);
		}
		String problem = DebugVariables.editProblem(old);
		if( problem != null ) {
			throw new IllegalArgumentException(what+" can't be changed as text: "+problem+".");
		}
		boolean single = !(old instanceof List<?>) && !(old instanceof Map<?, ?>);
		return DebugVariables.parseValue(old, single ? unquoted(text) : text);
	}

	private static String unquoted(String text) {
		if( text.length() >= 2 && (text.charAt(0) == '"' || text.charAt(0) == '\'') && text.charAt(text.length()-1) == text.charAt(0) ) {
			return text.substring(1, text.length()-1);
		}
		return text;
	}
}
