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
package org.sitemesh;

/**
 * A {@link SiteMeshContext} for a web request, whose attributes it can look up.
 *
 * <p>Implemented by the servlet context ({@code org.sitemesh.webapp.WebAppContext},
 * servlet request attributes) and the WebFlux one (exchange attributes), so that
 * code such as {@link org.sitemesh.config.RequestAttributeDecoratorSelector} works
 * with either without depending on the servlet API.</p>
 */
public interface RequestAttributeSource {

    /**
     * @param name the attribute name
     * @return the value of the request attribute, or {@code null} if it is not set
     */
    Object getRequestAttribute(String name);
}
