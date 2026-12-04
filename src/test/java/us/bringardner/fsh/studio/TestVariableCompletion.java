package us.bringardner.fsh.studio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Which names the variable completion offers (the choosing of names; the pop-up is the library's). */
public class TestVariableCompletion {

	@Test
	public void theNamesThatStartTheWordAreOfferedInOrder() {
		List<String> names = List.of("beta", "album", "alpha", "x");
		assertEquals(List.of("album", "alpha"), VariableCompletion.matching(names, "al"));
		assertEquals(List.of("album", "alpha", "beta", "x"), VariableCompletion.matching(names, ""));
		assertEquals(List.of(), VariableCompletion.matching(names, "zz"));
	}

	@Test
	public void aNameFshCantUseAsAVariableIsLeftOut() {
		List<String> names = List.of("ok", "1st", "a-b", "$0", "_under");
		assertEquals(List.of("_under", "ok"), VariableCompletion.matching(names, ""));
	}

	@Test
	public void noNamesOrANullGiveNone() {
		assertEquals(List.of(), VariableCompletion.matching(null, "a"));
		assertEquals(List.of(), VariableCompletion.matching(List.of(), "a"));
	}
}
