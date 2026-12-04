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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Supplier;

import javax.swing.text.JTextComponent;

import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.autocomplete.BasicCompletion;
import org.fife.ui.autocomplete.Completion;
import org.fife.ui.autocomplete.DefaultCompletionProvider;

import us.bringardner.fsh.debug.Watchpoint;

/**
 * Completes the names of the script's variables in a text field (a breakpoint's condition and log
 * message, a watchpoint's variable): a list of the names that start the word at the caret, shown
 * while typing and with the completion key (Ctrl+Space). The names are those of the variables as
 * they are when it is asked, so they follow the script from stop to stop.
 */
final class VariableCompletion {

	private VariableCompletion() {
	}

	/** The variable names that start with the prefix, in order; a name fsh can't use as a variable is left out. */
	static List<String> matching(Collection<String> names, String prefix) {
		TreeSet<String> sorted = new TreeSet<>();
		if( names != null ) {
			for(String name : names) {
				if( name != null && name.startsWith(prefix) && Watchpoint.isValidName(name) ) {
					sorted.add(name);
				}
			}
		}
		return new ArrayList<>(sorted);
	}

	/** Completes variable names in the field, from the names the supplier gives each time it is asked. */
	static AutoCompletion install(JTextComponent field, Supplier<? extends Collection<String>> names) {
		DefaultCompletionProvider provider = new DefaultCompletionProvider() {
			@Override
			public List<Completion> getCompletions(JTextComponent tc) {
				clear();
				Collection<String> now = names.get();
				if( now != null ) {
					for(String name : matching(now, "")) {
						addCompletion(new BasicCompletion(this, name));
					}
				}
				return super.getCompletions(tc);
			}
		};
		AutoCompletion completion = new AutoCompletion(provider);
		completion.setAutoActivationEnabled(true);
		completion.setAutoActivationDelay(300);
		completion.install(field);
		return completion;
	}
}
