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
 * Checks decorator names before an integration resolves them as view names,
 * and decorator paths before it dispatches to them.
 *
 * <p>A decorator name is meant to be a plain template name; see
 * {@link #isSafe(String)} for the names that are refused. Decorator paths are
 * checked so that they stay under the decorator prefix; see
 * {@link #isSafePath(String)}.</p>
 */
public final class DecoratorViewNames {

    private DecoratorViewNames() {
    }

    /**
     * @param name a decorator name about to be resolved as a view name
     * @return whether it is a plain template name: non-blank, and free of
     *         {@code :}, Thymeleaf expression markers (<code>${</code>, <code>*{</code>,
     *         <code>#{</code>, <code>@{</code>, <code>~{</code>), the URL characters
     *         {@code %}, {@code ?}, {@code ;} and {@code #}, backslashes,
     *         {@code ..} segments and control characters
     */
    public static boolean isSafe(String name) {
        if (name == null || name.trim().isEmpty()) {
            return false;
        }
        if (name.indexOf(':') >= 0 || name.indexOf('?') >= 0 || name.indexOf('#') >= 0
                || name.contains("${") || name.contains("*{") || name.contains("@{") || name.contains("~{")) {
            return false;
        }
        return isSafePath(name);
    }

    /**
     * Check a decorator path that is dispatched to, or read, as a path within
     * the web application (one starting with {@code /}), so that it stays
     * under the decorator prefix.
     *
     * @param path a decorator path
     * @return whether it is non-blank, and free of {@code ..} segments
     *         (in the part before any {@code ?}), {@code %}, {@code ;},
     *         backslashes and control characters
     */
    public static boolean isSafePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            return false;
        }
        if (path.indexOf('%') >= 0 || path.indexOf(';') >= 0 || path.indexOf('\\') >= 0) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            if (Character.isISOControl(path.charAt(i))) {
                return false;
            }
        }
        // A dispatcher takes the query string off before it normalizes the path.
        int query = path.indexOf('?');
        String pathOnly = query >= 0 ? path.substring(0, query) : path;
        for (String segment : pathOnly.split("/")) {
            if (segment.equals("..")) {
                return false;
            }
        }
        return true;
    }
}
