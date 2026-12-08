/*
 *    Copyright 2009-2026 SiteMesh authors.
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */
package org.sitemesh.config;

import junit.framework.TestCase;

public class DecoratorViewNamesTest extends TestCase {

    public void testAcceptsPlainTemplateNames() {
        for (String name : new String[] {"default", "decorators/main", "layouts/admin-page", "a.b/c_d", "layouts/__base"}) {
            assertTrue(name, DecoratorViewNames.isSafe(name));
        }
    }

    public void testRefusesNamesResolversGiveSpecialMeaning() {
        for (String name : new String[] {null, "", "  ", "redirect:/elsewhere", "forward:/WEB-INF/x",
                "main :: header", "__${x}__::.x", "${x}", "*{x}",
                "#{msg}", "@{/u}", "~{frag}", "../other", "decorators/../../other", "a\\b", "a\nb", "%2e%2e/other", "main?x", "main;x", "main#x"}) {
            assertFalse(String.valueOf(name), DecoratorViewNames.isSafe(name));
        }
    }

    public void testAcceptsDecoratorPaths() {
        for (String path : new String[] {"/WEB-INF/decorators/main.jsp", "/decorators/main.html", "/layouts/__base",
                "/decorators/./main.html", "/decorators/main.jsp?x=1", "/decorators/main.jsp?x=../y"}) {
            assertTrue(path, DecoratorViewNames.isSafePath(path));
        }
    }

    public void testRefusesPathsThatLeaveTheirPrefix() {
        for (String path : new String[] {null, "", "/WEB-INF/decorators/../admin/report", "/decorators/..",
                "/decorators/%2e%2e/admin", "/decorators/..;/admin", "/decorators\\..\\admin", "/a\nb",
                "/decorators/..?x", "/decorators/..?", "/decorators/../?x"}) {
            assertFalse(String.valueOf(path), DecoratorViewNames.isSafePath(path));
        }
    }
}
