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

package org.sitemesh.webapp;

import org.sitemesh.config.DecoratorViewNames;
import org.sitemesh.BaseSiteMeshContext;
import org.sitemesh.RequestAttributeSource;
import org.sitemesh.SiteMeshContext;
import org.sitemesh.config.PathMapper;
import org.sitemesh.content.Content;
import org.sitemesh.content.ContentProcessor;
import org.sitemesh.content.ContentProperty;
import org.sitemesh.tagprocessor.util.CharSequences;
import org.sitemesh.webapp.contentfilter.BasicSelector;
import org.sitemesh.webapp.contentfilter.HttpServletResponseBuffer;
import org.sitemesh.webapp.contentfilter.HttpServletRequestFilterable;
import org.sitemesh.webapp.contentfilter.ResponseMetaData;
import org.sitemesh.webapp.contentfilter.io.HttpContentType;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.Writer;
import java.nio.CharBuffer;
import java.util.logging.Logger;

/**
 * SiteMesh {@link SiteMeshContext} implementation specifically for webapps running in a Servlet
 * container. Makes {@link HttpServletRequest}, {@link HttpServletResponse} and
 * {@link ServletContext} available to web-app specific SiteMesh components.
 *
 * @author Joe Walnes
 * @author Mike Cannon-Brookes
 */
public class WebAppContext extends BaseSiteMeshContext implements RequestAttributeSource {

    /**
     * Key that the {@link ContentProperty} is stored under in the {@link HttpServletRequest}
     * attribute. It is "org.sitemesh.content.Content".
     */
    public static final String CONTENT_KEY = Content.class.getName();

    /**
     * Key that the {@link WebAppContext} is stored under in the {@link HttpServletRequest}
     * attribute. It is "org.sitemesh.SiteMeshContext".
     */
    public static final String CONTEXT_KEY = SiteMeshContext.class.getName();
    
    /**
     * The name of the request attribute under which the original
     * servlet path is made available to the target of a forward
     */
    static final String FORWARD_SERVLET_PATH = "jakarta.servlet.forward.servlet_path";

    private final String contentType;
    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final ServletContext servletContext;
    private final ResponseMetaData metaData;
    private final boolean includeErrorPages;
    private final DispatchMode dispatchMode;

    /** Resolved once from {@link #dispatchMode} at construction (a context is
     * per-request and single-threaded), so {@link DispatchMode#DETECT} inspects
     * the servlet container only once. */
    private final boolean useIncludeForDispatch;

    private final static Logger logger = Logger.getLogger(WebAppContext.class.getName());

    /**
     * Equivalent to {@link #WebAppContext(String, HttpServletRequest,
     * HttpServletResponse, ServletContext, ContentProcessor, ResponseMetaData,
     * boolean, DispatchMode)} with {@link DispatchMode#DETECT}.
     *
     * @param contentType Content type of the response being decorated.
     * @param request The current request.
     * @param response The current response.
     * @param servletContext The servlet context, used to obtain the {@link RequestDispatcher}.
     * @param contentProcessor Processor used to parse content (including the decorator output).
     * @param metaData Additional response metadata (e.g. last-modified) gathered while buffering.
     * @param includeErrorPages Whether error pages should be decorated too.
     */
    public WebAppContext(String contentType, HttpServletRequest request,
                         HttpServletResponse response, ServletContext servletContext,
                         ContentProcessor contentProcessor, ResponseMetaData metaData,
                         boolean includeErrorPages) {
        this(contentType, request, response, servletContext, contentProcessor, metaData,
                includeErrorPages, DispatchMode.DETECT);
    }

    /**
     * @param contentType Content type of the response being decorated.
     * @param request The current request.
     * @param response The current response.
     * @param servletContext The servlet context, used to obtain the {@link RequestDispatcher}.
     * @param contentProcessor Processor used to parse content (including the decorator output).
     * @param metaData Additional response metadata (e.g. last-modified) gathered while buffering.
     * @param includeErrorPages Whether error pages should be decorated too.
     * @param dispatchMode How decorators are dispatched (include vs forward). Null is
     *                     treated as {@link DispatchMode#DETECT}.
     */
    public WebAppContext(String contentType, HttpServletRequest request,
                         HttpServletResponse response, ServletContext servletContext,
                         ContentProcessor contentProcessor, ResponseMetaData metaData,
                         boolean includeErrorPages, DispatchMode dispatchMode) {
        super(contentProcessor);
        this.contentType = contentType;
        this.request = request;
        this.response = response;
        this.servletContext = servletContext;
        this.metaData = metaData;
        this.includeErrorPages = includeErrorPages;
        this.dispatchMode = dispatchMode != null ? dispatchMode : DispatchMode.DETECT;
        this.useIncludeForDispatch = this.dispatchMode.useInclude(
                servletContext != null ? servletContext.getServerInfo() : null);
    }

    /**
     * @return The current request.
     */
    public HttpServletRequest getRequest() {
        return request;
    }

    /**
     * @param name the attribute name
     * @return the servlet request attribute of that name, or {@code null}
     */
    @Override
    public Object getRequestAttribute(String name) {
        return request.getAttribute(name);
    }

    /**
     * @return The current response.
     */
    public HttpServletResponse getResponse() {
        return response;
    }

    /**
     * @return The servlet context.
     */
    public ServletContext getServletContext() {
        return servletContext;
    }

    /**
     * @return Content type of the response being decorated.
     */
    public String getContentType() {
        return contentType;
    }

    /**
     * @return The request path, as determined by {@link #getRequestPath(HttpServletRequest)}.
     */
    public String getPath() {
        return getRequestPath(request);
    }

    /**
     * Determine the path of a request (servlet path plus path info), taking
     * forwarded requests into account.
     *
     * @param request The request to determine the path of.
     * @return The request path.
     */
    public static String getRequestPath(HttpServletRequest request) {
        String result   =  null;
        
        //Bugfix Servlet 3.1 spec forward
        if (request.getAttribute(FORWARD_SERVLET_PATH) != null) {
        	result = (String) request.getAttribute(FORWARD_SERVLET_PATH);
        } else {
        	result = request.getServletPath();
        }
        
        String pathInfo = request.getPathInfo();

        if (pathInfo != null) {
        	result = result + pathInfo;
        }
        
        // getServletPath() returns null unless the mapping corresponds to a servlet
        if (result == null) {
            String requestURI = request.getRequestURI();
            if (request.getPathInfo() != null) {
                // strip the pathInfo from the requestURI
                return requestURI.substring(0, requestURI.indexOf(request.getPathInfo()));
            } else {
                return requestURI;
            }
        } else if ("".equals(result)) {
            // in servlet 2.4, if a request is mapped to '/*', getServletPath returns null (SIM-130)
            return request.getPathInfo();
        } else {
            return result;
        }
    }

    /**
     * Dispatches to another path to render a decorator.
     *
     * <p>This path may anything that handles a standard request (e.g. Servlet,
     * JSP, MVC framework, etc).</p>
     *
     * <p>The end point can access the {@link ContentProperty} and {@link SiteMeshContext} by using
     * looking them up as {@link HttpServletRequest} attributes under the keys
     * {@link #CONTENT_KEY} and
     * {@link #CONTEXT_KEY} respectively.</p>
     */
    @Override
    protected void decorate(String decoratorPath, Content content, Writer out) throws IOException {
        HttpServletRequest filterableRequest = new HttpServletRequestFilterable(request);
        // Wrap response so output gets buffered.
        HttpServletResponseBuffer responseBuffer = new HttpServletResponseBuffer(response, metaData, new BasicSelector(new PathMapper<Boolean>(), includeErrorPages) {
            @Override
            public boolean shouldBufferForContentType(String contentType, String mimeType, String encoding) {
                return true; // We know we should buffer.
            }
        });
        // Buffer without re-stamping the response's own content type back onto
        // it (or resetting it via setContentType(null) when none is set yet).
        responseBuffer.enableBuffering(new HttpContentType(response.getContentType()).getEncoding());

        // It's possible that this is reentrant, so we need to take a copy
        // of additional request attributes so we can restore them afterwards.
        Object oldContent = request.getAttribute(CONTENT_KEY);
        Object oldContext = request.getAttribute(CONTEXT_KEY);

        request.setAttribute(CONTENT_KEY, content);
        request.setAttribute(CONTEXT_KEY, this);

        try {
            // Main dispatch.
            dispatch(filterableRequest, responseBuffer, decoratorPath);

            if (responseBuffer.getBufferedStatus() != 200) {
                logger.severe("Error %s processing decorator '%s'".formatted(responseBuffer.getStatus(), decoratorPath));
            }

            // Write out the buffered output.
            CharBuffer buffer = responseBuffer.getBuffer();
            CharSequences.appendTo(out, buffer);
        } catch (ServletException e) {
            //noinspection ThrowableInstanceNeverThrown
            throw (IOException) new IOException("Could not dispatch to decorator").initCause(e);
        } finally {
            // Restore previous state.
            request.setAttribute(CONTENT_KEY, oldContent);
            request.setAttribute(CONTEXT_KEY, oldContext);
        }
    }

    /**
     * Dispatch to the actual path. This method can be overriden to provide different ways of dispatching
     * (such as cross web-app).
     *
     * <p>Whether this uses {@code forward()} or {@code include()} is governed
     * by the configured {@link DispatchMode} (default {@link DispatchMode#DETECT}).
     * {@code forward()} lets the decorator's {@code setDateHeader}/{@code Last-Modified}
     * reach {@link HttpServletResponseBuffer} for conditional-GET, but is unsafe
     * on Tomcat 11+ (it unwraps SiteMesh's response wrapper and commits a blank
     * response); {@code include()} is safe everywhere but drops the decorator's
     * {@code Last-Modified}. See {@link DispatchMode} for the full trade-off.</p>
     *
     * @param request The request to dispatch with.
     * @param response The response the decorator output is written to (typically a buffer wrapper).
     * @param path Path of the decorator to dispatch to.
     * @throws ServletException If the path is refused by {@link DecoratorViewNames#isSafePath(String)},
     *         no dispatcher exists for it, or the dispatch fails.
     * @throws IOException If the dispatch fails with an I/O error.
     */
    protected void dispatch(HttpServletRequest request, HttpServletResponse response, String path)
            throws ServletException, IOException {
        // Keep the path under the decorator prefix.
        if (!DecoratorViewNames.isSafePath(path)) {
            throw new ServletException("Refusing SiteMesh decorator path '" + path
                    + "': it may not contain '..' segments, '%', ';' or '\\'");
        }
        RequestDispatcher dispatcher = servletContext.getRequestDispatcher(path);
        if (dispatcher == null) {
            throw new ServletException("Not found: " + path);
        }
        if (useIncludeForDispatch) {
            dispatcher.include(request, response);
        } else {
            dispatcher.forward(request, response);
        }
    }

    /**
     * The {@link DispatchMode} this context dispatches decorators with.
     *
     * @return The configured dispatch mode (never null).
     */
    public DispatchMode getDispatchMode() {
        return dispatchMode;
    }

}
