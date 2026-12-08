SiteMesh 3: Official repository
=========

## Kiss Good Bye to Boilerplate HTML Code!!
## Get Up and Running with a Single JAR. No Configuration Needed, Just Drop it in!

[Learn SiteMesh 3 in 5 Minutes](https://github.com/sitemesh/sitemesh3/blob/master/QUICKSTART.md)

Currently maintained versions:

| 3.1.x | 3.2.x | 3.3.x | 3.4.x |
| --------------- | --------------- | --------------- | --------------- |
| Java 8+ | Java 17+ | Java 17+ | Java 17+ |
| Servlet API 3.0-4.0.1 | Jakarta EE 9/10 | Jakarta EE 11 | Jakarta EE 11 |
| Spring Boot 2.x | Spring Boot 3.x | Spring Boot 4.1 | Spring Boot 4.2 |
| Jetty 9.x, 10.x | Jetty 11.x, 12.x | Jetty 12.x | Jetty 12.x |
| Tomcat 8.x, 9.x | Tomcat 10.x, 11.x | Tomcat 11.x | Tomcat 11.x |
|[3.1.x](https://github.com/sitemesh/sitemesh3/tree/3.1.x)|[3.2.x](https://github.com/sitemesh/sitemesh3/tree/3.2.x)|[3.3.x](https://github.com/sitemesh/sitemesh3/tree/3.3.x)| [Master Branch](https://github.com/sitemesh/sitemesh3)|
|[Java Docs](https://sitemesh.github.io/sitemesh3/javadoc/3.1.x/)||||
| [Download 3.1.1](https://github.com/sitemesh/sitemesh3/releases/tag/3.1.1) | [Download 3.2.1](https://github.com/sitemesh/sitemesh3/releases/tag/3.2.1)| [Download 3.3.0](https://github.com/sitemesh/sitemesh3/releases/tag/3.3.0)| [Download 3.4.0-RC1](https://github.com/sitemesh/sitemesh3/releases/tag/3.4.0-RC1)|

[Website / Documentation (Built with Offline Generator)](https://sitemesh.github.io/sitemesh-website/)

## Installing:

For a servlet web application, add `sitemesh-webfilter`. It registers the SiteMesh filter on `/*` by itself (via `@WebFilter`), so no `web.xml` entry is needed:

```gradle
dependencies {
    // ... other dependencies
    runtimeOnly 'org.sitemesh:sitemesh-webfilter:3.4.0-RC1'
}
```

```xml
<dependencies>
    <!-- ... other dependencies -->
    <dependency>
        <groupId>org.sitemesh</groupId>
        <artifactId>sitemesh-webfilter</artifactId>
        <version>3.4.0-RC1</version>
    </dependency>
</dependencies>
```

If you download the jars instead, place both `sitemesh-webfilter` and `sitemesh` in `/WEB-INF/lib`. The core `org.sitemesh:sitemesh` artifact on its own does not register a filter: use it when you declare the filter in `web.xml` yourself (see [Setup](#setup)), register your own `ConfigurableSiteMeshFilter` subclass, or run SiteMesh offline.

or if you are using Spring Boot, use the config free starter (see example application):

```gradle
dependencies {
    // ... other dependencies
    runtimeOnly 'org.sitemesh:spring-boot-starter-sitemesh:3.4.0-RC1'
}
```

```xml
<dependencies>
    <!-- ... other dependencies -->
    <dependency>
        <groupId>org.sitemesh</groupId>
        <artifactId>spring-boot-starter-sitemesh</artifactId>
        <version>3.4.0-RC1</version>
    </dependency>
</dependencies>
```

For a Spring WebFlux application, use the WebFlux starter instead (new in 3.4.0, available from the [snapshot repository](#snapshots) until 3.4.0 is released). It decorates Thymeleaf and FreeMarker views on Netty, with the same `sitemesh.*` properties; see [CONFIGURATION.md](CONFIGURATION.md#spring-webflux) and the `examples/webflux` application:

```gradle
dependencies {
    implementation 'org.sitemesh:spring-boot-starter-sitemesh-webflux:3.4.0-RC1'
}
```

Both starters are thin: the auto-configuration itself lives in `spring-boot-sitemesh-autoconfigure`, and the view integrations in `spring-webmvc-sitemesh` and `spring-webflux-sitemesh`, which also work without Spring Boot.

### Snapshots:
If you would like to use the latest features, you can use the latest build from our [snapshot repository](https://central.sonatype.com/repository/maven-snapshots/org/sitemesh/):

```gradle
repositories {
    mavenCentral() 
    maven { url "https://central.sonatype.com/repository/maven-snapshots/" }
}
```
```gradle
dependencies {
    runtimeOnly 'org.sitemesh:sitemesh-webfilter:3.4.0-SNAPSHOT'
}
```
or
```gradle
dependencies {
    runtimeOnly 'org.sitemesh:sitemesh:3.4.0-SNAPSHOT'
}
```

### Java module names:
The jars are not modularized (they have no `module-info`), but from 3.4.0 each declares a stable `Automatic-Module-Name`, so on the module path they get these names instead of ones derived from the jar file name:

| Artifact                       | Module name               |
|--------------------------------|---------------------------|
| `sitemesh`                     | `org.sitemesh`            |
| `sitemesh-webfilter`           | `org.sitemesh.webfilter`  |
| `spring-webmvc-sitemesh`       | `org.sitemesh.webmvc`     |
| `spring-webflux-sitemesh`      | `org.sitemesh.webflux`    |
| `spring-boot-sitemesh-autoconfigure` | `org.sitemesh.autoconfigure` |
| `spring-boot-starter-sitemesh` | `org.sitemesh.starter`    |
| `spring-boot-starter-sitemesh-webflux` | `org.sitemesh.starter.webflux` |

`sitemesh-webfilter`'s filter class moved to `org.sitemesh.webfilter.Sitemesh` in 3.4.0; see below.

### Upgrading to 3.4:
Most applications need no changes. These are the changes that can affect yours:

- **The filter class of `sitemesh-webfilter` moved** from `org.sitemesh.config.Sitemesh` to `org.sitemesh.webfilter.Sitemesh`, so that no two jars share a package (the module system refuses that). Containers find it by its `@WebFilter` annotation, so nothing changes unless you named the old class yourself, e.g. in `web.xml`; use the new name there.
- **`ContainerTweaks` is gone**, with `TomcatTweaks`, `WebLogicTweaks` and `ContentBufferingFilter`'s `initContainerTweaks()` / `getContainerTweaks()`. They worked around containers SiteMesh 3.4 no longer runs on, and were off by default. A subclass that overrode `initContainerTweaks()` must drop the override.
- **`DispatchMode.useInclude` takes the server info string** (`servletContext.getServerInfo()`) instead of a `ServletContext`, so that the enum has no servlet types and `sitemesh.dispatch-mode` can be set in a Spring WebFlux application.
- **The Spring Boot auto-configuration moved** to its own jar, `spring-boot-sitemesh-autoconfigure` (same package and class names), which both starters bring in. Only a build that depends on the auto-configuration classes without the starter needs to add it.
- **The config file is reloaded on a background thread**, `sitemesh-config-reload-<filter name>`, instead of being checked by requests (at most once a second); see [Reloading the config file](CONFIGURATION.md#reloading-the-config-file). The thread is started only for a config file on disk; set the `autoReload` init-param to `false` to have none. A `getAutoReloadCheckInterval()` override that returns 0 or less now means every millisecond, not every request. A subclass's `reloadRequired()` and `reloadIfNecessary()` are called on that thread, with no request in progress.
- **Decorator names and paths are checked**. A decorator path starting with `/` may not contain `..` segments, `%`, `;` or backslashes, so it stays under the decorator prefix. This applies to every decorator path, including those in your mappings: a mapping such as `../shared/layout.jsp` is now refused, so name the decorator by a path under the prefix (or set the prefix so that it is). With an empty prefix, any path is under it. A decorator name that the Spring integrations resolve as a view may in addition not contain `:` (so no `redirect:` or `forward:` prefix, and no Thymeleaf `::` fragment), template expressions (`${`, `*{`, `#`, `@{`, `~{`) or `?`, and may not resolve to a redirect. A refused decorator fails the request.
- **Each jar declares an `Automatic-Module-Name`** (see [Java module names](#java-module-names)). On the module path, a `requires` that used the name derived from the jar file (e.g. `requires sitemesh;`) must use the new name (`requires org.sitemesh;`).
- **`RequestAttributeDecoratorSelector` accepts any attribute value**, using its `toString()`, where a value that was not a `String` used to fail.

## Building:
You can build each respective version by checking out that particular branch as follows:

3.1.x
```
git clone https://github.com/sitemesh/sitemesh3
git checkout 3.1.x
./gradlew jar
```

3.2.x
```
git clone https://github.com/sitemesh/sitemesh3
./gradlew jar
```

a **jar** will be available in the following location

```
./sitemesh/build/libs/sitemesh-XX.XX.XX-SNAPSHOT.jar
```


## SiteMesh 3 Overview

* SiteMesh is a web-page layout and decoration framework and web- application integration framework to aid in creating sites consisting of pages for which a consistent look/feel, navigation and layout scheme is required.
* SiteMesh intercepts requests to any static or dynamically generated HTML page requested through the web-server, processes the content and then merges it with one or more decorators to build the final result.
* SiteMesh can also be used compose large pages of smaller pages and layouts.
* SiteMesh is fast. Really fast.
* SiteMesh can be used in Java based web-applications, or applied to content as an offline job.
* SiteMesh is extensible.

## What's New in SiteMesh 3?

SiteMesh 3 has been completely rebuilt from the ground up. It's more efficient, easier to use and extensible. While the code is new, it still holds the same values of SiteMesh 2, namely simplicity, robustness and performance.

### New Content Processor Architecture

The internals of how SiteMesh processes content have been radically changed. The result is typically a 3X gain in throughput and half the memory usage (based on some typical sized samples).

The new architecture also opens up new possibilities for upcoming features...

### Decorator Chaining

Decorators can now be chained together in a website. That is, content can be decorated, then decorated again (and again). The new architecture of the content processor means there is little overhead in applying multiple decorators.

### No Tie-ins to Templating Systems

No longer do you need to commit to JSP or Velocity to build your decorators. Like content, decorators can be generated by any technology - even static .html files.

### Simplified Configuration

Want to configure purely through Java code, through XML, through Spring, or even by convention. It's your choice. And it's easy to plug in your own configuration mechanism.

### Spring Boot AutoConfiguration Starter

Use the Spring Boot Starter and be up and running in seconds. As of 3.3.0 the starter integrates with Spring MVC at the `ViewResolver` level by default — decoration happens inside view rendering, avoiding the response-buffering pitfalls of servlet-filter decoration on Tomcat 11+ (and making it work with frameworks like Grails). The classic servlet-filter integration — which also decorates static `.html` files and non-MVC content — remains available via `sitemesh.integration=filter`. See `CONFIGURATION.md`. Since 3.4.0, `spring-boot-starter-sitemesh-webflux` does the same for Spring WebFlux applications.

### Offline Site Generation

[Working Example Here](https://github.com/sitemesh/sitemesh-website/)

SiteMesh comes with tools to allow you decorators to content for static websites as an offline task. This can be invoked from a command line tool, an Ant task or through a Java API.

Can be used to cut the cost of hosting (no Java runtime needed on servers) or simplify distribution (e.g. include web-site as part of a downloaded package).

### Code Modernization

Under the hood, over 10 years worth of cruft has been cleaned up. This means a simpler API. And many long-standing design decisions have been revisited, which has made the things above possible, and opens the possibility of your own extensions.

The various extension APIs have been revisited to make the easier to understand, with useful hooks and clear documentation.

### Reusable Core Building Blocks

Many of the underlying building blocks of SiteMesh are useful to other applications. These have been decoupled from the code, allowing you to reuse them in your own application, even if you don't intend to use SiteMesh.

* The ContentBufferingFilter is a reusable Servlet Filter that intercepts responses and allows modifications to be made to the content.
* The HTML TagProcessor is a high-performant and extensible tag parser that allows for extraction and transformations of content.
### Relicensed under the Apache Software License v2.0

This license is used much more widely and approved by many organizations

## Getting Started with SiteMesh 3

### Introduction

This tutorial is a quick introduction to using SiteMesh3 in a web-application. It covers:

* A high level overview of how SiteMesh3 works
* Installation and configuration
* Building and applying a simple decorator
It is recommended you read the high level SiteMesh 3 Overview before this tutorial.

### SiteMesh in web applications

In a web application, SiteMesh acts as a Servler Filter. It allows requests to be handled by the Servlet engine as normal, but the resulting HTML (referred to as the content) will be intercepted before being returned to the browser.

The intercepted content has certain properties extracted (typically the contents of the <title>, <head> and <body> tags and is then passed on to a second request that should return the common look and feel for the site (referred to as the decorator). The decorator contains placeholders for where the properties extracted from the content should be inserted.

Under the hood, a key component of the SiteMesh architecture is the content processor. This is an efficient engine for transforming and extracting content from HTML content. For most users, it's fine to use it as it comes, but it is also possible to define your own transformation and extraction rules.

SiteMesh does not care what technologies are used to generate the content or the decorator. They may be static files, Servlet, JSPs, other filters, MVC frameworks, etc. So long as it's served by the Servlet engine, SiteMesh can work with it.

### Dependencies

Running SiteMesh requires at least:

* JDK 17
* A Jakarta Servlet 6.1 (Jakarta EE 11) container, such as Tomcat 11 or Jetty 12
* The SiteMesh runtime library, added as described in [Installing](#installing) (or downloaded and placed in /WEB-INF/lib/)

### Setup

If you use `sitemesh-webfilter`, the filter is already registered and you can skip this step. With the core `sitemesh` artifact, insert the SiteMesh Filter in /WEB-INF/web.xml:

```xml
<web-app>

  <filter>
    <filter-name>sitemesh</filter-name>
    <filter-class>org.sitemesh.config.ConfigurableSiteMeshFilter</filter-class>
  </filter>

  <filter-mapping>
    <filter-name>sitemesh</filter-name>
    <url-pattern>/*</url-pattern>
  </filter-mapping>

</web-app>
```
Deploy the web-application to your Servlet container. From this point onwards, this tutorial assumes the web-app is running at http://myserver/.

### Creating a decorator

The decorator contains the common layout and style that should be applied to the pages in the web application. It is a template that contains place holders for the content's <title>,<head> and <body> elements.

At the bare minimum, it should contain:

```html
<html>
  <head>
    <title><sitemesh:write property="title"/></title>
    <sitemesh:write property="head"/>
  </head>
  <body>
    <sitemesh:write property="body"/>
  </body>
</html>
```
The` <sitemesh:write property="..."/>` tag will be rewritten by SiteMesh to include properties extracted from the content. There are more properties that can be extracted from the content and it's possible to define your own rules - that will be covered in another tutorial.

The bare minimum decorator isn't very useful. Let's add some style and a bit of common layout.

Create the file /WEB-INF/decorators/decorator.html in your web-app, containing:

```html
<html>
  <head>
    <title>SiteMesh example: <sitemesh:write property="title"/></title>
    <style>
      /* Some CSS */
     body { font-family: arial, sans-serif; background-color: #ffffcc; }
     h1, h2, h3, h4 { text-align: center; background-color: #ccffcc;
                      border-top: 1px solid #66ff66; }
     .mainBody { padding: 10px; border: 1px solid #555555; }
     .disclaimer { text-align: center; border-top: 1px solid #cccccc;
                   margin-top: 40px; color: #666666; font-size: smaller; }
    </style>
    <sitemesh:write property="head"/>
  </head>
  <body>

    <h1 class="title">SiteMesh example site: <sitemesh:write property="title"/></h1>

    <div class="mainBody">
      <sitemesh:write property="body"/>
    </div>

    <div class="disclaimer">Site disclaimer. This is an example.</div>

  </body>
</html>
```
In this example, the decorator is a static .html file, but if you want the decorator to be more dynamic, technologies such as JSP, FreeMarker, etc can be used. SiteMesh doesn't care - it just needs a path that can be served content by the Servlet engine.

### Configuration

SiteMesh needs to be configured to know about this decorator and what it should do with it.

The configuration file should be created at /WEB-INF/sitemesh3.xml:

```xml
<sitemesh>
  <mapping path="/*" decorator="decorator.html"/>
</sitemesh>
```
This tells SiteMesh that requests matching the path /* (i.e. all requests) should be decorated with the decorator.html we just created. Decorator names are resolved against the /WEB-INF/decorators/ prefix, which `<decorator-prefix>` can change.

If you don't like the idea of having to use XML to configure SiteMesh, don't worry - there are alternative mechanisms including directly in WEB-INF/web.xml, programatically through a Java API, through Spring, by naming convention, or any custom way you may choose to plug in. These are explained further in another article.

### Creating some content

Now to create some content. This is defined in plain HTML content. Create /hello.html:

```html
<html>
  <head>
    <title>Hello World</title>
    <meta name="description" content="A simple page">
  </head>
  <body>
    <p>Hello <strong>world</strong>!</p>
  </body>
</html>
```
Like the decorator, the content may be static files or dynamically generated by the Servlet engine (e.g. JSP).

### The result

Pointing your browser to http://myserver/hello.html will serve the content you just created, with the decorator applied. The resulting merged HTML will look like this:

```html
<html>
  <head>
    <title>SiteMesh example: Hello World</title>
    <style>
      /* Some CSS */
      body { font-family: arial, sans-serif; background-color: #ffffcc; }
      h1, h2, h3, h4 { text-align: center; background-color: #ccffcc;
                       border-top: 1px solid #66ff66; }
      .mainBody { padding: 10px; border: 1px solid #555555; }
      .disclaimer { text-align: center; border-top: 1px solid #cccccc;
                    margin-top: 40px; color: #666666; font-size: smaller; }
    </style>
    <meta name="description" content="A simple page">
  </head>
  <body>

    <h1 class="title">SiteMesh example site: Hello World</h1>

    <div class="mainBody">
      <p>Hello <strong>world</strong>!</p>
    </div>

    <div class="disclaimer">Site disclaimer. This is an example.</div>

  </body>
</html>
```
As you can see, the <title>, <head> and <body> have been extracted from the content and inserted into the decorator template.

### Summary

A quick recap:

* SiteMesh is installed by adding `sitemesh-webfilter` to the webapp, or the core `sitemesh` jar plus a filter (with mapping) in /WEB-INF/web.xml
* It can be configured by creating a /WEB-INF/sitemesh3.xml file, or through other configuration methods
* The filter intercepts requests to Content, runs it through the Content Processor and merges with a Decorator
* The Content is defined by an HTML page, that contains the vanilla HTML content of the site
* The Decorator is also defined by an HTML page, that contains the look and feel of the site, and placeholder <sitemesh:write> tags to indicate where the Content should be merged in
* The Content Processor contains the rules for extracting and transforming the content - it has some simple default rules and can be customized

## Configuring SiteMesh 3

SiteMesh supports two main approaches to configurations - XML or Java. It's up to you which you use. In fact, you can even use them both.

Html
* Simplest to get started with
* Use meta tags to define your decorators and skip configuration completely.
* Avoids need for any configuration file

XML
* Easy to get started with
* Automatically reloads when config file changes
* Does not require Java programming

Java
* Allows for greater customization of SiteMesh
* Avoids yet another configuration file
* Can be used from higher level languages such as JRuby, Groovy, Scala...

### Html Configuration

All you have to do is add a meta tag inside of your web page and SiteMesh will do the rest of the work!

Example
```html
<html>
  <head>
      <title>Hello World</title>
      <meta name="decorator" content="decorator.html"/>
  </head>
  <body>
    <h1>This page will be decorated :)</h1>
  </body>
</html>
```

### XML based configuration

The configuration file should live in /WEB-INF/sitemesh3.xml in your web-application.

Example
```xml
<sitemesh>
  <mapping path="/*" decorator="decorator.html"/>
  <mapping path="/admin/*" decorator="admin-decorator.html"/>
</sitemesh>
```

### Java based configuration

To use the Java based configuration, subclass org.sitemesh.config.ConfigurableSiteMeshFilter and overload the applyCustomConfiguration(SiteMeshFilterBuilder builder) method. You shall be passed an object that you can use to configure SiteMesh. You then deploy this filter in to your web-application.

#### Example

```java
public class MySiteMeshFilter extends ConfigurableSiteMeshFilter {
    @Override
    protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
        builder.addDecoratorPath("/*", "decorator.html")
                .addDecoratorPath("/admin/*", "admin/decorator.html");
    }
}
```

Note: The SiteMeshFilterBuilder class supports a chainable API where each method returns an instance of itself. This is a convenience, but you don't have to use this style.

Note: If you also have an XML config file, SiteMesh will load this before calling applyCustomConfiguration(). This allows you to use XML for some configuration and Java for more advanced aspects.

### Configuring Decorator Mappings

This is the most common configuration applied to SiteMesh - mapping which decorators are applied based on the paths.

Things you can do:

* Map a default decorator to all paths
* Map a decorator to a specific path
* Map multiple decorators to a path - each decorator is applied to the result of the previous
* Map a decorator to several paths at once
* Exclude a path from being decorated

Note: a pattern such as `/admin/*` matches everything below `/admin/` but not `/admin` itself. To cover both, map both paths.

#### XML
```xml
<sitemesh>
  <!-- Map default decorator. This shall be applied to all paths if no other paths match. -->
  <mapping decorator="default-decorator.html"/>

  <!-- Map decorators to path patterns. -->
  <mapping path="/admin/*" decorator="another-decorator.html"/>
  <mapping path="/*.special.jsp" decorator="special-decorator.html"/>

  <!-- Alternative convention. This is more verbose but allows multiple decorators
       to be applied to a single path. -->
  <mapping>
    <path>/articles/*</path>
    <decorator>article.html</decorator>
    <decorator>rwo-page-layout.html</decorator>
    <decorator>common.html</decorator>
  </mapping>

  <!-- A mapping can also list several paths, e.g. a section and its index page.
       This works for exclude="true" mappings too. -->
  <mapping>
    <path>/reports</path>
    <path>/reports/*</path>
    <decorator>reports.html</decorator>
  </mapping>

  <!-- Exclude path from decoration. -->
  <mapping path="/javadoc/*" exclude="true"/>
  <mapping path="/brochures/*" exclude="true"/>

</sitemesh>
```

#### Java
```java
public class MySiteMeshFilter extends ConfigurableSiteMeshFilter {

  @Override
  protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
           // Map default decorator. This shall be applied to all paths if no other paths match.
    builder.addDecoratorPath("/*", "default-decorator.html") 
           // Map decorators to path patterns. 
           .addDecoratorPath("/admin/*", "another-decorator.html")
           .addDecoratorPath("/*.special.jsp", "special-decorator.html")
           // Map multiple decorators to the a single path.
           .addDecoratorPaths("/articles/*", "article.html",
                                             "two-page-layout.html", 
                                             "common.html")
           // Map a decorator to a section and its index page.
           .addDecoratorPath("/reports", "reports.html")
           .addDecoratorPath("/reports/*", "reports.html")
           // Exclude path from decoration.
           .addExcludedPath("/javadoc/*")
           .addExcludedPath("/brochures/*");
  }
}
```

### Advanced Configuration

For most users, the decorator mappings above should be enough. But if you want more options...

#### MIME Types

By default, SiteMesh will only intercept responses that set the Content-Type HTTP header to text/html.

This can be altered to allow SiteMesh to intercept responses for other types. This is only applicable for the SiteMesh Filter - it is ignored by the offline site builder.

#### XML
```xml
<sitemesh>
  <mime-type>text/html</mime-type>
  <mime-type>application/vnd.wap.xhtml+xml</mime-type>
  <mime-type>application/xhtml+xml</mime-type>
  ...
</sitemesh>
```

#### Java
```java
public class MySiteMeshFilter extends ConfigurableSiteMeshFilter {

  @Override
  protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
    builder.setMimeTypes("text/html", "application/xhtml+xml", "application/vnd.wap.xhtml+xml");
  }

}
```
### Deploying Tag Rule Bundles
An advanced feature of SiteMesh is the ability to define custom rules that manipulate tags on a page. These are classes that implement org.sitemesh.content.tagrules.TagRuleBundle.

#### XML
```xml
<sitemesh>
  <content-processor>
    <tag-rule-bundle class="com.something.CssCompressingBundle"/>
    <tag-rule-bundle class="com.something.LinkRewritingBundle"/>
  </content-processor>
  ...
</sitemesh>
```
#### Java
```java
public class MySiteMeshFilter extends ConfigurableSiteMeshFilter {
    
  @Override
  protected void applyCustomConfiguration(SiteMeshFilterBuilder builder) {
    builder.addTagRuleBundles(new CssCompressingBundle(), new LinkRewritingBundle());
  }

}
```

These bundles are added to the default ones (`CoreHtmlTagRuleBundle` and `DecoratorTagRuleBundle`). To install only your own, clear the defaults first:

#### XML
```xml
<sitemesh>
  <content-processor clear-tag-rule-bundles="true">
    <tag-rule-bundle class="com.something.MyHtmlBundle"/>
    <tag-rule-bundle class="org.sitemesh.content.tagrules.decorate.DecoratorTagRuleBundle"/>
  </content-processor>
</sitemesh>
```
#### Filter init-params / properties
```
clearTagRuleBundles=true
tagRuleBundles=com.something.MyHtmlBundle,org.sitemesh.content.tagrules.decorate.DecoratorTagRuleBundle
```
#### Java
```java
builder.clearTagRuleBundles().addTagRuleBundles(new MyHtmlBundle(), new DecoratorTagRuleBundle());
```

Clearing removes every bundle configured up to that point: init-params are read before the XML file, and the XML file before `applyCustomConfiguration()`, so `clear-tag-rule-bundles` in the XML also drops bundles added by the `tagRuleBundles` init-param. Keep `DecoratorTagRuleBundle`, as these examples do, unless you mean to drop it: without it, decorators' `<sitemesh:write>` tags are not processed, with no error.

## Building Offline Websites with SiteMesh 3
A new feature in SiteMesh 3 is being able to apply decorators to content as an offline task, typically as part of a build step.

If both your content and your decorators are static, this offers a few benefits:

Allows final content to be distributed as pre-generated folder. Useful for including documentation with products without having to include a full Servlet compliant web-server.
Cuts down server loads - most web-server architectures are optimized for serving static files.
Provides more flexibility on where you can host content.
It's also possible to reuse decorators and configuration between a web application that generates decorated content on the fly, and offline generated files.

### Usage
There are a few different approaches to invoking the SiteMesh offline generator:

1. Command line interface
2. Apache Ant task
3. Java API (this can be embedded in applications, or used from higher level languages such as JRuby, Groovy or Scala)

Each of these can have the mappings of the decorators passed directly to them, or load from the SiteMesh configuration file.

Use the approach that suits your project.

### Command line interface

You can invoke the command line interface by running the executable sitemesh.jar. It requires Java 17 but no other dependencies. Files are read and written as UTF-8.

Invoking on it's own will output a detailed help message:

```
java -jar sitemesh-3.x.jar
```

**Arguments**

The following arguments need to be passed to the command line:

-src	Required	Path to source directory, containing content and decorators
-dest	Required	Path to destination directory, where decorated content will be written
-config	Optional	Path to configuration file (defaults to WEB-INF/sitemesh3.xml in the source directory, if present)
-decoratorMappings	Optional	Path pattern to decorator mappings, e.g. '/*=/main.html,/page*=/page.html|/main.html' (chain decorators with |)
FILE1 FILE2 FILE3...	Required	List of content files to apply decorators to. These must be relative to the src directory

**Example**
```
java -jar sitemesh-3.x.jar -src project/src -config project/sitemesh.xml -dest project/build index.html page1.html page2.html
```

### Ant Task

#### Overview

The sitemesh.jar comes prepackaged with a custom Ant task that can be used for offline processing. Like the command line, it reads and writes files as UTF-8. In the following examples, we're going to look at how to install and use the SiteMeshTask to generate static content in the offline mode.

#### SiteMeshTask

The SiteMeshTask defines the following attributes:

1. destDir - The output folder in which all of the decorated files will be placed.
2. config - The location of the SiteMesh configuration file.
3. srcdir - The source directory which contains all of the files to be decorated.
4. includes - An Ant style filter of what files to include. 
5. excludes - An Ant style filter of what files to exclude.

The SiteMeshTask can also accept the following child nodes:

1. include / exclude - Standard Ant patterns applied to srcdir, as an alternative to the includes and excludes attributes.
2. sitemeshfileset - A custom SiteMesh FileSet that supports an additional attribute called "decorator" which applies that decorator to every file the FileSet selects, and an optional "destdir".

#### Getting started!

The below provides a high level outline of what steps we're going to cover in this section.

1. Create a SiteMesh configuration file.
2. Register the SiteMeshTask with Ant
3. Define the <sitemesh/> node.
4. Execute Ant

##### 1. Creating the SiteMesh configuration file

The SiteMeshTask can be given a configuration file to tell SiteMesh how to decorate files. The power of this feature is that the configuration is then externalized from the **build.xml** file. In our first two examples, we're going to show how to use this form of the SiteMeshTask. Below is a very simple SiteMesh configuration file that applies the main.html decorator to all pages.

```xml
<sitemesh>
  <mapping path="/*" decorator="/decorators/main.html"/>
</sitemesh>
```

##### 2. Registering SiteMeshTask with Ant
In order to use SiteMesh from within Ant, the first thing you will need to do is register the SiteMeshTask with Ant using the following **<taskdef/>** declaration.

```xml
<project name="my-ant-project">

  <taskdef name="sitemesh" 
           classname="org.sitemesh.ant.SiteMeshTask"
           classpath="path/to/sitemesh-3.x.jar"/>

  ...

</project>
```

For more information on registering custom tasks within Ant, please see Writing Ant Tasks.

##### 3. Define the <sitemesh/> node.

Now that we've created the SiteMesh configuration file and registered the SiteMeshTask with Ant, it's time to start using SiteMesh within our tasks.

**Using the sitemesh task without a fileset.**

Let's look at how to provide **<sitemesh/>** with a configuration file and tell it what directories to include or exclude.

In this example, we're going to process all of the files stored in "project/src" and place the decorated files into "project/build".
```xml
<project name="my-ant-project">

  <target name="my-target">
    <sitemesh srcdir="project/src"
              config="project/sitemesh.xml"
              destdir="project/build"
              includes="**/*.html"
              excludes="decorators/*"/>
  </target>

</project>
```

The benefit to the above is that all configuration is externalized from the **build.xml** file.

**Using the sitemesh task with the sitemeshfileset**

In the below example, multiple source folders are used by provided a sitemeshfileset. This provides greater control over what folders should be included or excluded, but still leverage a common destination folder and configuration file.

```xml
<project name="my-ant-project">


  <target name="my-target">

    <sitemesh destdir="site/documentation"
              config="config/sitemesh.xml">

      <sitemeshfileset dir="documentation">
        <include name="**/*.html"/>
        <exclude name="private/*"/>
      </sitemeshfileset>

      <sitemeshfileset dir="presentation">
        <include name="**/*.html"/>
      </sitemeshfileset>

    </sitemesh>
  </target>

</project>
```

**Using the sitemesh task with the sitemeshfileset with an associated decorator**

In our final example, a decorator will be used on each sitemeshfileset.

```xml
<project name="my-ant-project">

  <target name="my-target">
    <sitemesh destdir="site/documentation">
      <sitemeshfileset dir="documentation"
                       decorator="decorators/private.html">
        <include name="private/*.html"/>
      </sitemeshfileset>
    </sitemesh>
  </target>

</project>
```

Repo version check:
```
./gradlew dependencyUpdates
```
