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

import org.sitemesh.RequestAttributeSource;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.content.Content;

import java.io.IOException;

/**
 * {@link org.sitemesh.DecoratorSelector} implementation that selects a decorator based on
 * a request attribute (default: <code>decorator.name</code>), falling back to the
 * {@link MetaTagBasedDecoratorSelector} behavior if the attribute is not set.
 *
 * <p>The attribute is read from contexts that implement {@link RequestAttributeSource}:
 * servlet request attributes in a servlet application, exchange attributes in a
 * Spring WebFlux one.</p>
 *
 * <p>Multiple chained decorators can be specified using commas.</p>
 */
public class RequestAttributeDecoratorSelector<C extends SiteMeshContext> extends MetaTagBasedDecoratorSelector<C>{
    private String decoratorAttribute = "decorator.name";

    /**
     * Set the name of the request attribute holding the decorator path(s).
     *
     * @param decoratorAttribute request attribute name (default: <code>decorator.name</code>)
     * @return this instance, to allow method chaining
     */
    public RequestAttributeDecoratorSelector setDecoratorAttribute(String decoratorAttribute) {
        this.decoratorAttribute = decoratorAttribute;
        return this;
    }

    public String[] selectDecoratorPaths(Content content, C siteMeshContext) throws IOException {
        String decorator = null;

        if (siteMeshContext instanceof RequestAttributeSource source) {
            Object value = source.getRequestAttribute(decoratorAttribute);
            decorator = value != null ? value.toString() : null;
        }

        return decorator != null? convertPaths(DecoratorChains.split(decorator)) :
            super.selectDecoratorPaths(content, siteMeshContext);
    }
}
