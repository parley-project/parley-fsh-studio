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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import us.bringardner.fsh.studio.core.RemoteDebug.Mode;

/**
 * What Debug Remote's settings say is missing, and that the last ones used are kept; and what
 * {@link DapSession} makes of the text of a value.
 */
public class TestRemoteDebug {

	@TempDir
	Path dir;

	@Test
	public void whatIsMissingIsSaid() {
		RemoteDebug r = new RemoteDebug();
		assertEquals(RemoteDebug.DEFAULT_PORT, r.getPort());
		assertEquals(Mode.REMOTE_FILE, r.getMode());
		assertEquals("Give the machine's name or address", r.problem());
		assertThrows(IOException.class, () -> r.connect(null));
		r.setHost(" build1 ");
		assertEquals("Give the script's path on that machine", r.problem());
		r.setMode(Mode.ATTACH);
		assertNull(r.problem());
		assertEquals("build1:4711", r.where());
		r.setPort(0);
		assertEquals("The port is a number from 1 to 65535", r.problem());
		r.setPort(70000);
		assertNotNull(r.problem());
		r.setPort(22);
		r.setMode(Mode.REMOTE_FILE);
		assertEquals("Give the script's path on that machine", r.problem());
		r.setPath(" /opt/x.fsh ");
		assertNull(r.problem());
		assertEquals("/opt/x.fsh", r.getPath());
		// (attach needs no path)
		r.setPath("");
		r.setMode(Mode.ATTACH);
		assertNull(r.problem());
		r.setHost("::1");
		assertEquals("[::1]:22", r.where());

		assertEquals(4711, RemoteDebug.parsePort(" 4711 "));
		for(String bad : new String[] {"", "0", "65536", "-1", "port", null, "47 11"}) {
			assertEquals(-1, RemoteDebug.parsePort(bad), String.valueOf(bad));
		}
	}

	@Test
	public void theLastOneUsedIsKeptInTheConfiguration() throws Exception {
		File file = dir.resolve("Config.xml").toFile();
		Configuration config = Configuration.createDefault();
		// (never null, and a copy: changing what was read changes nothing kept)
		assertEquals("", config.getRemoteDebug().getHost());
		config.getRemoteDebug().setHost("changed");
		assertEquals("", config.getRemoteDebug().getHost());

		config.setRemoteDebug(new RemoteDebug("build1", 5000, Mode.REMOTE_FILE, "/opt/x.fsh"));
		config.save(file);
		RemoteDebug read = Configuration.load(file).getRemoteDebug();
		assertEquals("build1", read.getHost());
		assertEquals(5000, read.getPort());
		assertEquals(Mode.REMOTE_FILE, read.getMode());
		assertEquals("/opt/x.fsh", read.getPath());
		assertNull(Configuration.getLoadError());
	}

	@Test
	public void quotesComeOffAString() {
		assertEquals("a b", DapSession.unquote("\"a b\""));
		assertEquals("say \"hi\"\n\tback\\slash", DapSession.unquote("\"say \\\"hi\\\"\\n\\tback\\\\slash\""));
		assertEquals("7", DapSession.unquote("7"));
		assertEquals("array[3]", DapSession.unquote("array[3]"));
		assertEquals("", DapSession.unquote("\"\""));
		assertEquals("\"", DapSession.unquote("\""));
		assertEquals("", DapSession.unquote(null));
	}
}
