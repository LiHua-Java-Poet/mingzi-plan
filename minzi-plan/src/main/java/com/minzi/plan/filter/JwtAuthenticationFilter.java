package com.minzi.plan.filter;


import com.alibaba.fastjson.JSON;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.SlidingWindowUtils;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.utils.AppJwtUtil;
import com.minzi.common.utils.DateUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import lombok.extern.java.Log;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpMethod;

import jakarta.annotation.Priority;
import jakarta.annotation.Resource;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;


@Log
@Priority(50)
@WebFilter(filterName = "jwtAuthenticationFilter", urlPatterns = {"/app/*"})
public class JwtAuthenticationFilter implements Filter {

    @Value("${filter.passage}")
    private String passageUriArray;

    @Resource
    private SlidingWindowUtils slidingWindow;

    @Resource
    private RedisTemplate<String, Object> redisTemplate;

    @Resource
    private UserContext userContext;

    private Set<String> passageUri = new HashSet<>();

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {

        String[] split = passageUriArray.split(",");
        passageUri.addAll(Arrays.asList(split));
        log.info("过滤器初始化");
        Filter.super.init(filterConfig);
    }

    @Override
    public void destroy() {
        log.info("过滤器销毁");
        Filter.super.destroy();
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain) throws IOException, ServletException {

        HttpServletRequest httpServletRequest = (HttpServletRequest) servletRequest;
        HttpServletResponse httpServletResponse = (HttpServletResponse) servletResponse;
        //请求的接口地址
        String requestURI = httpServletRequest.getRequestURI();
        servletResponse.setCharacterEncoding("UTF-8");
        servletResponse.setContentType("application/json");
        //流量限制
        if (!slidingWindow.allowRequest(httpServletRequest.getRequestURI())) {
            PrintWriter writer = httpServletResponse.getWriter();
            httpServletResponse.setHeader("Access-Control-Allow-Origin", "*");
            writer.write(JSON.toJSONString(R.error(-407, "服务器繁忙，请稍后再试")));
            return;
        }

        if (!HttpMethod.OPTIONS.toString().equals(((HttpServletRequest) servletRequest).getMethod()) && !passageUri.contains(requestURI)) {
            //鉴权
            String token = httpServletRequest.getHeader("Token");

            if (token == null) {
                PrintWriter writer = httpServletResponse.getWriter();
                httpServletResponse.setHeader("Access-Control-Allow-Origin", "*");
                writer.write(JSON.toJSONString(R.error(-402, "token为空，请检查")));
                return;
            }
            //鉴权
            if (!validateToken(token)) {
                PrintWriter writer = servletResponse.getWriter();
                httpServletResponse.setHeader("Access-Control-Allow-Origin", "*");
                writer.write(JSON.toJSONString(R.error(-406, "token无效")));
                return;
            }
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }
        filterChain.doFilter(servletRequest, servletResponse);
    }

    private boolean validateToken(String token) {
        //从redis中取出来用户的信息
        HashOperations<String, String, Object> hashOps = redisTemplate.opsForHash();
        Map<String, Object> entries = hashOps.entries(token);
        entries.get("id");
        entries.get("name");
        entries.get("userName");
        if (entries.isEmpty()) return false;
        userContext.setUserInfo(entries.get("name").toString(), entries.get("userName").toString(), Long.parseLong(entries.get("id").toString()),Integer.parseInt(entries.get("type").toString()));
        return !entries.isEmpty();
    }

}
