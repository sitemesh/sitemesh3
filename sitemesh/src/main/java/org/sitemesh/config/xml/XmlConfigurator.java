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

package org.sitemesh.config.xml;

import org.sitemesh.DecoratorSelector;
import org.sitemesh.config.DecoratorChains;
import org.sitemesh.config.ObjectFactory;
import org.sitemesh.builder.BaseSiteMeshBuilder;
import org.sitemesh.content.tagrules.TagRuleBundle;
import org.sitemesh.content.ContentProcessor;
import org.w3c.dom.Element;

import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * Configures a SiteMesh builder from an XML config file (typically <code>/WEB-INF/sitemesh3.xml</code>),
 * applying the settings common to all builder types (tag rule bundles, content processor,
 * decorator selector, decorator mappings and decorator prefix).
 *
 * @author Joe Walnes
 */
public class XmlConfigurator {

    private final Xml xml;
    private final ObjectFactory objectFactory;

    /**
     * @param objectFactory factory used to instantiate objects from their class names
     * @param siteMeshElement root <code>&lt;sitemesh&gt;</code> element of the XML config
     */
    public XmlConfigurator(ObjectFactory objectFactory, Element siteMeshElement) {
        this.objectFactory = objectFactory;
        this.xml = new Xml(siteMeshElement);
    }

    /**
     * Apply the XML configuration common to all builder types (tag rule bundles,
     * content processor, decorator selector, decorator mappings and decorator prefix)
     * to the builder.
     *
     * @param builder builder to configure
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void configureCommon(BaseSiteMeshBuilder<?, ?, ?> builder) {

        // Custom DecoratorSelector
        String customDecoratorSelector = xml.child("decorator-selector").text();
        if (customDecoratorSelector != null) {
            ((BaseSiteMeshBuilder) builder).setCustomDecoratorSelector(
                    (DecoratorSelector) objectFactory.create(customDecoratorSelector));
        }

        // TagRuleBundles. clear-tag-rule-bundles="true" removes the bundles configured so far
        // (the defaults, and any from earlier configuration) before this element's are added.
        if (isTrue(xml.child("content-processor").attribute("clear-tag-rule-bundles"))) {
            builder.clearTagRuleBundles();
        }
        for(Xml tagRuleBundle : xml.child("content-processor").children("tag-rule-bundle")) {
            String tagRuleBundleName = tagRuleBundle.attribute("class");
            if (tagRuleBundleName != null) {
                builder.addTagRuleBundle((TagRuleBundle) objectFactory.create(tagRuleBundleName));
            }
        }

        // Custom ContentProcessor
        String contentProcessorName = xml.child("content-processor").attribute("class");
        if (contentProcessorName != null) {
            builder.setCustomContentProcessor(
                    (ContentProcessor) objectFactory.create(contentProcessorName));
        }

        // Decorator mappings
        for (Xml mapping : xml.children("mapping")) {
            List<Xml> paths = mapping.children("path");
            if (!paths.isEmpty()) {
                for (Xml path : paths) {
                    addDecoratorPaths(builder, mapping, path.text());
                }
            } else {
                addDecoratorPaths(builder, mapping, mapping.attribute("path", "/*"));
            }
        }

        String decoratorPrefix = xml.child("decorator-prefix").text();
        if (decoratorPrefix != null) {
            builder.setDecoratorPrefix(decoratorPrefix);
        }
    }

    private void addDecoratorPaths(BaseSiteMeshBuilder<?, ?, ?> builder, Xml mapping, String path) {
        List<String> decorators = new ArrayList<String>();
        // Each value may itself be a comma-separated chain, as in <meta name="decorator">.
        if (mapping.attribute("decorator") != null) {
            decorators.addAll(Arrays.asList(DecoratorChains.split(mapping.attribute("decorator"))));
        }
        for (Xml decorator : mapping.children("decorator")) {
            if (decorator.text() != null) {
                decorators.addAll(Arrays.asList(DecoratorChains.split(decorator.text())));
            }
        }

        builder.addDecoratorPaths(path, decorators);
    }
    
    private static boolean isTrue(String string) {
        String lower = string == null ? "" : string.trim().toLowerCase(Locale.ROOT);
        return lower.equals("true") || lower.equals("1") || lower.equals("yes");
    }

    /**
     * @return factory used to instantiate objects from their class names
     */
    protected ObjectFactory getObjectFactory() {
        return objectFactory;
    }

}
