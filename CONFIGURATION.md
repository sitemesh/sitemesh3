# XML Configuration Defaults

The following is `/WEB-INF/sitemesh3.xml` file that shows default settings that may be overriden.  These settings are not required because this configuration is demonstrating what the default setting is and what you would change if you would prefer something else.
```xml
<sitemesh>
  <decorator-selector>org.sitemesh.config.MetaTagBasedDecoratorSelector</decorator-selector>
  <decorator-prefix>/WEB-INF/decorators/</decorator-prefix>
  <include-error-pages>false</include-error-pages>
  <dispatch-mode>detect</dispatch-mode>
</sitemesh>
```

Decorator Mapping Support
```xml
<sitemesh>
  <mapping path="/*" decorator="default.html"/>
  <mapping path="/Pretty/*" decorator="bootstrap.jsp"/>
  <mapping path="/assets/*" exclude="true" />
</sitemesh>
```

| Option              | Description                                                                                                                                                                                                                                                                                                                      |
|---------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| decorator-selector  | The Decorator Selector to be used. This controls how decorators are applied to content.  This can be done based on path, meta tags, request attributes, etc. Examples include `MetaTagBasedDecoratorSelector`, `PathBasedDecoratorSelector`, `RequestAttributeDecoratorSelector`. The default is `MetaTagBasedDecoratorSelector` |
| decorator-prefix    | The default prefix/location of decorators.  You can set this to blank `""` if you wish to have decorators in more than one location. The default value is `/WEB-INF/decorators/`, except that a `decorator-selector` gets no prefix unless `decorator-prefix` is also set                                                                                                                                                 |
| include-error-pages | Whether responses with an error status (400 and above) are decorated. The same setting applies when a decorator itself responds with an error status. The default value is `false` (the Spring Boot starter's `sitemesh.includeErrorPages` defaults to `true`). |
| dispatch-mode       | How the decorator is dispatched: `include`, `forward`, or `detect`. `forward` lets the decorator's `Last-Modified` propagate (conditional-GET) but commits a blank response on Tomcat 11+; `include` is safe everywhere but drops the decorator's `Last-Modified`; `detect` (the default) uses `include` on Tomcat 11+ and `forward` elsewhere. |
| content-processor   | Configures how pages are parsed. `<tag-rule-bundle class="..."/>` children add `TagRuleBundle`s to the defaults (`CoreHtmlTagRuleBundle`, `DecoratorTagRuleBundle`); `clear-tag-rule-bundles="true"` removes the defaults, and any bundles added before the XML file is read (e.g. by the `tagRuleBundles` init-param), first, so only the listed bundles are installed. The init-param / properties equivalents are `tagRuleBundles` and `clearTagRuleBundles=true`. A `class` attribute replaces the whole `ContentProcessor` instead. |
| mapping             | Specifies a PathBasedDecoratorSelector mapping using a `path` and (`decorator` or `exclude`) attributes.  Use `decorator` if you want to apply the specified decorator to that path or `exclude` if you want that path excluded from decoration. Instead of the attributes, a mapping can contain several `<path>` elements (all get the same decorators or exclusion) and several `<decorator>` elements (applied as a chain); the `decorator` attribute also accepts a comma-separated chain, like the `<meta name="decorator">` tag. `/foo/*` does not match `/foo` itself, so list both paths to cover a section and its index page. |

## Reloading the config file

`ConfigurableSiteMeshFilter` (and the `sitemesh-webfilter` filter built on it) reloads `sitemesh3.xml` when the file changes. The check runs on a background daemon thread named `sitemesh-config-reload-<filter name>`, once a second (override `getAutoReloadCheckInterval()` to change that). Requests never wait for it: they use the current configuration until the new one is ready, and a request already running when the new one is swapped in finishes with the one it started with. If the changed file cannot be loaded (malformed XML, an unknown class), the error is logged at `SEVERE` and the previous configuration stays in use until the file changes again; a failure that repeats on every check is logged once.

The thread is started by the filter's `init()` and stopped by its `destroy()`, which waits up to 10 seconds for a reload in progress, then interrupts it; a reload that finishes after `destroy()` is discarded. Only a config file on disk is watched: for one read from inside a packed `.war` or from the class path (`classpath:`), which cannot change, no thread is started. In an unpacked web app the path is watched even while no file is there, so a config file added later is loaded. Turn reloading off with the `autoReload` filter init-param (`false`); then no thread is started either.

Before 3.4.0, requests checked the file themselves, at most once per interval. A subclass that overrides `reloadRequired()` or `reloadIfNecessary()` now has them called on the reload thread, with no request in progress; override `shouldCheckForChanges()` to watch a config that is not a file on disk.

# Spring Boot Starter Configuration

The `spring-boot-starter-sitemesh` starter (Spring Boot 4.x) supports two integration styles, selected by the `sitemesh.integration` property:

| Integration                       | What gets decorated                                                                                                            | When to use                                                                                                                                                                                                                              |
|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `view-resolver` **(default)**     | Everything rendered through Spring MVC's `ViewResolver`/`View` pipeline (Thymeleaf, FreeMarker, JSP, and Spring Boot's `error` view). | The default. Decoration happens inside MVC view rendering, so it does not buffer the servlet response and is immune to the Tomcat 11+ `forward()` wrapper-unwrapping problem (see `dispatch-mode` above). Required for frameworks whose view rendering forwards internally, e.g. Grails. |
| `filter`                          | Any `text/html` servlet response: MVC views, static `.html` resources, servlet output, container error pages.                    | Opt in when you need to decorate content that does not flow through Spring MVC views. On Tomcat 11+, JSP views additionally need `InternalResourceViewResolver.setAlwaysInclude(true)`.                                                    |

Decorator selection properties (`sitemesh.decorator.*`) are shared by both integrations:

```yaml
sitemesh:
#  integration: filter            # default is view-resolver
  decorator:
    prefix: /decorators/          # location of decorators (note: NOT /WEB-INF/decorators/ in the starter)
    metaTag: decorator            # <meta name="..."> tag used to pick a decorator per page
    default: default.html         # decorator applied to /* when set
    attribute:                    # request attribute to select decorators (switches to RequestAttributeDecoratorSelector)
    tagRuleBundles:               # extra TagRuleBundle classes, comma separated
    clearTagRuleBundles: false    # true drops the default bundles, leaving only tagRuleBundles (since 3.4.0)
    exclusions: /assets/*         # paths never decorated (filter integration and WebFlux)
    mappings:
      - path: /admin/*
        decorator: admin.html
      - path: /board/*
        decorator: board.html,default.html   # comma-separated decorators are applied as a chain
  dispatchMode: detect            # include | forward | detect — how decorators are dispatched
```

`sitemesh.decorator.default` and each mapping's `decorator` accept a comma-separated list of decorators, which are applied as a chain (the content is decorated by the first, the result by the next, and so on) — the same syntax the `<meta name="decorator">` tag supports.

`sitemesh.includeErrorPages` (default `true`) is also shared: in both integrations it controls whether responses with an error status (>= 400) — e.g. Spring Boot's `error` view — are still decorated. `sitemesh.filter.order` (default `29`) applies to the filter integration only.

The two integrations parse pages with slightly different default rules: the view-resolver integration also installs `Sm2TagRuleBundle`, which exposes SiteMesh 2 style properties (`page.XXX` from `<content tag="XXX">` and `<parameter>` blocks, `<html>` attributes, and `frameset`). The filter integration does not; add `org.sitemesh.content.tagrules.html.Sm2TagRuleBundle` to `sitemesh.decorator.tagRuleBundles` if your decorators read those properties.

Note: `sitemesh.decorator.exclusions` applies to the **filter integration** and to **WebFlux** (see below), not to the Spring MVC view-resolver integration. That integration decides decoration per resolved view and has no path-exclusion concept — a view either resolves through a wrapped `ViewResolver` (and is decorated according to the meta tag / attribute / mappings) or it doesn't.

All `sitemesh.*` properties are bound through a typed `SiteMeshProperties` class, so the auto-configuration jar (`spring-boot-sitemesh-autoconfigure`, which both starters bring in) ships `spring-configuration-metadata.json` and IDEs auto-complete and document the keys. `sitemesh.integration`, `sitemesh.dispatchMode` and `sitemesh.viewResolver.wrapMode` are typed as enums: an unrecognized value fails application startup instead of silently falling back to the default (or, for `sitemesh.integration`, silently switching SiteMesh off).

Frameworks that build on the starter (Grails' GSP layouts, for example) can gate their own configuration with `@ConditionalOnSiteMeshIntegration(Integration.VIEW_RESOLVER)` or `@ConditionalOnSiteMeshWrapMode(WrapMode.BEAN_INSTANCE)`, the conditions the starter itself uses. They bind the properties exactly as the starter does, so the framework and the starter always agree on which integration and wrap mode are active.

View-resolver-integration-only properties:

| Property                                | Default           | Description                                                                                                                                                                                                                       |
|-----------------------------------------|-------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `sitemesh.viewResolver.wrapMode`        | `delegate`        | `delegate` registers a single non-invasive high-precedence resolver that delegates to every leaf `ViewResolver` bean and decorates what they resolve — no resolver bean is replaced or retyped; `bean-definition` rewrites a single named bean definition; `bean-instance` wraps a single named live bean (use for frameworks where the resolver bean appears late in the lifecycle, e.g. Grails). The former `all` mode was removed in 3.3.0: `delegate` covers multi-engine installs without changing bean identities, and setting `wrapMode=all` now fails startup (enum binding). |
| `sitemesh.viewResolver.targetBeanName`  | `jspViewResolver` | The bean to wrap in the single-target modes (`bean-definition` / `bean-instance`). Ignored by `delegate`.                                                                                                                          |
| `sitemesh.viewResolver.decoratableMediaTypes` | `text/html, application/xhtml+xml` | `delegate` mode only: media types (without parameters, case-insensitive) whose views are decorated. The winning view is never replaced — a view declaring any other content type (e.g. `application/json`) passes through untouched, and views declaring no content type are always considered decoratable. |

Decorator paths that start with `/` (e.g. `/decorators/default.html`) are dispatched through the servlet container — typically a static resource under `src/main/resources/static/`. Paths without a leading `/` are resolved as Spring MVC logical view names, so a decorator can itself be a Thymeleaf/FreeMarker template.

If decoration cannot engage (a misconfigured `targetBeanName` in the single-target modes, or no leaf `ViewResolver` beans to delegate to in `delegate` mode), the starter logs a WARNING explaining that no views will be decorated.

A `View` a handler method resolves manually and returns directly bypasses `DispatcherServlet`'s resolver chain — and with it resolver-level decoration. Inject SiteMesh's resolver and decorate explicitly: `siteMeshViewResolver.decorate(view)`. Similarly, when `ContentNegotiatingViewResolver` selects an alternative-media-type candidate (JSON, XML, PDF, ...) offered by a leaf resolver directly, that representation goes out undecorated — deliberate scope: HTML layout decoration applies to the default HTML representation, not to alternative representations negotiated for other media types.

## Spring WebFlux

`spring-boot-starter-sitemesh-webflux` (since 3.4.0) brings SiteMesh to Spring WebFlux applications. It registers a `SiteMeshDelegatingReactiveViewResolver` in front of every WebFlux `ViewResolver` bean, the reactive counterpart of the `delegate` wrap mode: the view that would have rendered without SiteMesh is the one decorated, and no resolver bean is replaced. Spring Boot's error views (`templates/error/5xx.html`, `templates/error/error.html`, ...) render through the same resolvers, so error pages are decorated too.

WebFlux has only this integration: `sitemesh.integration=filter` switches SiteMesh off, and the servlet-only properties (`dispatchMode`, `filter.*`, `viewResolver.wrapMode`, `viewResolver.targetBeanName`) have no effect. These properties apply as in Spring MVC:

| Property | Default | Description |
|----------|---------|-------------|
| `sitemesh.decorator.*` | see above | Decorator selection: prefix, meta tag, request attribute (an exchange attribute here), default, mappings and tag rule bundles. |
| `sitemesh.decorator.exclusions` | none | Request paths whose pages are never decorated, matched against the decoded path within the application as in the filter integration: `/stream/*` matches every path below `/stream/` (`*` crosses `/`), but not `/stream` itself. Use it for a page that streams HTML (see below). |
| `sitemesh.includeErrorPages` | `true` | Whether pages with an error status (>= 400) are decorated. |
| `sitemesh.viewResolver.decoratableMediaTypes` | `text/html, application/xhtml+xml` | Media types whose views and renders are decorated. A view supporting none of them (e.g. a JSON view) is not wrapped, and a render negotiated to another type (e.g. a Thymeleaf `text/event-stream` render) goes out untouched. |

Decorators are found the way the Spring MVC view-resolver integration finds them, minus the servlet container:

- A decorator path starting with `/` is a static file, read from Spring Boot's static resource locations (`spring.web.resources.static-locations`, `classpath:/static/` and its siblings by default). With the default `/decorators/` prefix, `default.html` is `src/main/resources/static/decorators/default.html`, exactly as in a Spring MVC application. Paths containing `..` are refused.
- Any other name is a view name, resolved through the same resolvers as the page and rendered **with the page's model**, so a Thymeleaf or FreeMarker decorator can use the page's model attributes. Set `sitemesh.decorator.prefix` to `""` (or e.g. `decorators/`) to name view decorators; the prefix is prepended to every decorator name.

While a decorator renders, the page's `Content` and the `SiteMeshReactiveContext` are exchange attributes under `SiteMeshReactiveContext.CONTENT_KEY` and `CONTEXT_KEY`.

**Buffering and threading.** The page renders exactly as it would without SiteMesh, but its body is held in memory and merged into its decorators once the render completes, since SiteMesh needs the whole page to parse it. A streaming HTML render (Thymeleaf's chunked or data-driven mode, for example) therefore reaches the client only when it ends; exclude its path with `sitemesh.decorator.exclusions` to stream it. Renders of other media types, such as `text/event-stream`, pass straight through, and so do the fragments of a `FragmentsRendering` (each fragment is part of a page, so it gets no layout).

Rendering a decorator view blocks until it has written its output, so the merge runs on Reactor's bounded-elastic scheduler, never on a Netty event-loop thread. `SiteMeshReactiveViewResolver.setScheduler(...)` changes the scheduler, which must allow blocking, and `setDecoratorTimeout(...)` how long resolving a decorator view, and then rendering it, may each take (30 seconds by default) before the request fails; with a chain of decorators, each one gets its own timeout. Async model attributes (a `Mono` or `Flux` in the model) are subscribed to once and shared by the page and its decorators, so a remote call behind one is not repeated, and they are cancelled if the request is (a client that goes away).

Without Spring Boot, register a `SiteMeshReactiveViewResolver` that wraps your view resolver (or a `SiteMeshDelegatingReactiveViewResolver` bean, which wraps every other `ViewResolver` bean) with `ViewResolverRegistry.viewResolver(...)` in a `WebFluxConfigurer`; it lives in `org.sitemesh:spring-webflux-sitemesh`. Set its static locations with `setStaticLocations(...)` (default `classpath:/static/`).

