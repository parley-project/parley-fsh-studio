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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import us.bringardner.fsh.Console;
import us.bringardner.fsh.FshList;
import us.bringardner.fsh.ShellContext;

/** Run > Set Variable... for a script that runs here: a variable by name, or an element as name[key]. */
public class TestVariableExpression {

	private static ShellContext context() {
		ShellContext ctx = new ShellContext(new Console());
		ctx.setVariable("count", 5);
		ctx.setVariable("name", "old");
		ctx.setVariable("list", new ArrayList<Object>(List.of("a", "b", "c")));
		Map<String,Object> map = new LinkedHashMap<>();
		map.put("k", "v");
		ctx.setVariable("map", map);
		return ctx;
	}

	@Test
	public void aVariableThatIsNotSetIsMadeWithTheTextAsItsValue() {
		ShellContext ctx = context();
		VariableExpression.set(ctx, "fresh", "hello");
		assertEquals("hello", ctx.getVariables().get("fresh"));
		VariableExpression.set(ctx, "quoted", "\"a b\"");
		assertEquals("a b", ctx.getVariables().get("quoted"));
	}

	@Test
	public void aVariableThatIsSetKeepsItsType() {
		ShellContext ctx = context();
		VariableExpression.set(ctx, "count", "7");
		assertEquals(7, ((Number) ctx.getVariables().get("count")).intValue());
		VariableExpression.set(ctx, "name", "new");
		assertEquals("new", ctx.getVariables().get("name"));
		assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "count", "not a number"));
		assertEquals(7, ((Number) ctx.getVariables().get("count")).intValue());
	}

	@Test
	public void anElementOfAnArrayOrAnAssociativeArrayIsSetByItsKey() {
		ShellContext ctx = context();
		VariableExpression.set(ctx, "list[1]", "B");
		assertEquals(List.of("a", "B", "c"), ctx.getVariables().get("list"));
		VariableExpression.set(ctx, "map[k]", "w");
		assertEquals(Map.of("k", "w"), ctx.getVariables().get("map"));
		VariableExpression.set(ctx, "map['k']", "x");
		assertEquals(Map.of("k", "x"), ctx.getVariables().get("map"));
	}

	@Test
	public void anElementOfAScriptsOwnArrayIsSet() {
		ShellContext ctx = context();
		FshList array = new FshList();
		array.add("a");
		array.add("b");
		ctx.setVariable("array", array);
		VariableExpression.set(ctx, "array[1]", "B");
		Object now = ctx.getVariables().get("array");
		assertEquals(List.of("a", "B"), ((FshList) now).getValues());
	}

	@Test
	public void whatCantBeSetIsSaidWhy() {
		ShellContext ctx = context();
		assertEquals("'1bad' is not a variable or an element of one.",
				assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "1bad", "x")).getMessage());
		assertEquals("count is not an array.",
				assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "count[0]", "x")).getMessage());
		assertEquals("There is no element 9 in list.",
				assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "list[9]", "x")).getMessage());
		assertEquals("'x' is not an element number of list.",
				assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "list[x]", "x")).getMessage());
		assertEquals("There is no element z in map.",
				assertThrows(IllegalArgumentException.class, () -> VariableExpression.set(ctx, "map[z]", "x")).getMessage());
	}
}
