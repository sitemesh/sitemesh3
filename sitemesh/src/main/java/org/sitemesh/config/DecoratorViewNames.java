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

/**
 * Checks decorator names before an integration resolves them as view names.
 *
 * <p>A decorator name is meant to be a plain template name; see
 * {@link #isSafe(String)} for the names that are refused.</p>
 */
public final class DecoratorViewNames {

    private DecoratorViewNames() {
    }

    /**
     * @param name a decorator name about to be resolved as a view name
     * @return whether it is a plain template name: non-blank, and free of
     *         {@code :}, Thymeleaf expression markers (<code>${</code>, <code>*{</code>,
     *         <code>#{</code>, <code>@{</code>, <code>~{</code>), {@code __},
     *         backslashes, {@code ..} segments and control characters
     */
    public static boolean isSafe(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        if (name.indexOf(':') >= 0 || name.indexOf('\\') >= 0 || name.contains("__")
                || name.contains("${") || name.contains("*{") || name.contains("#{")
                || name.contains("@{") || name.contains("~{")) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (Character.isISOControl(name.charAt(i))) {
                return false;
            }
        }
        for (String segment : name.split("/")) {
            if (segment.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
