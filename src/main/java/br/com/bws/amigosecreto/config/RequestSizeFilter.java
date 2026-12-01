package br.com.bws.amigosecreto.config;

import br.com.bws.amigosecreto.application.exception.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Limite real para corpos JSON, inclusive quando não há Content-Length. */
public class RequestSizeFilter extends OncePerRequestFilter {
    private static final int MAX_BYTES=32768;
    private final ObjectMapper mapper;
    public RequestSizeFilter(ObjectMapper mapper) { this.mapper=mapper; }
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !(request.getMethod().equals("POST") || request.getMethod().equals("PUT"));
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        byte[] body=request.getInputStream().readNBytes(MAX_BYTES+1);
        if(body.length>MAX_BYTES) {
            response.setStatus(413); response.setContentType("application/json");
            mapper.writeValue(response.getOutputStream(),ApiError.of(413,"PAYLOAD_TOO_LARGE","O corpo da requisição excede 32 KiB."));
            return;
        }
        HttpServletRequestWrapper wrapped=new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                ByteArrayInputStream input=new ByteArrayInputStream(body);
                return new ServletInputStream() {
                    @Override public int read() { return input.read(); }
                    @Override public boolean isFinished() { return input.available()==0; }
                    @Override public boolean isReady() { return true; }
                    @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException("Somente leitura síncrona"); }
                };
            }
            @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8)); }
        };
        chain.doFilter(wrapped,response);
    }
}
