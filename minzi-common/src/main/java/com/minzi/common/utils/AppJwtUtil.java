package com.minzi.common.utils;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public class AppJwtUtil {

    // TOKEN的有效期一天（S）
    private static final int TOKEN_TIME_OUT = 86400;
    // 加密KEY
    private static final String TOKEN_ENCRY_KEY = "MDk4ZjZiY2Q0NjIxZDM3M2NhZGU0ZTgzMjYyN2I0ZjY";
    // 最小刷新间隔(S)
    private static final int REFRESH_TIME = 300;

    // 生产ID
    public static String getToken(Long id,String name,String userName){
        Map<String, Object> claimMaps = new HashMap();
        claimMaps.put("id",id);
        claimMaps.put("name",name);
        claimMaps.put("userName",userName);
        long currentTime = System.currentTimeMillis();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuedAt(new Date(currentTime))
                .subject("system")
                .issuer("plan")
                .audience().add("app").and()
                .compressWith(Jwts.ZIP.GZIP)
                .signWith(generalKey(), Jwts.SIG.HS512)
                .expiration(new Date(currentTime + TOKEN_TIME_OUT * 1000L))
                .addClaims(claimMaps)
                .compact();
    }

    /**
     * 获取token中的claims信息
     *
     * @param token
     * @return
     */
    public static Jws<Claims> getJws(String token) {
        return Jwts.parser()
                .verifyWith(generalKey())
                .build()
                .parseSignedClaims(token);
    }

    /**
     * 获取payload body信息
     *
     * @param token
     * @return
     */
    public static Claims getClaimsBody(String token) {
        try {
            return getJws(token).getBody();
        }catch (ExpiredJwtException e){
            return null;
        }
    }

    /**
     * 获取hearder body信息
     *
     * @param token
     * @return
     */
    public static JwsHeader getHeaderBody(String token) {
        return getJws(token).getHeader();
    }

    /**
     * 是否过期
     *
     * @param claims
     * @return -1：有效，0：有效，1：过期，2：过期
     */
    public static int verifyToken(Claims claims) {
        if(claims==null){
            return 1;
        }
        try {
            claims.getExpiration()
                    .before(new Date());
            // 需要自动刷新TOKEN
            if((claims.getExpiration().getTime()-System.currentTimeMillis())>REFRESH_TIME*1000){
                return -1;
            }else {
                return 0;
            }
        } catch (ExpiredJwtException ex) {
            return 1;
        }catch (Exception e){
            return 2;
        }
    }

    /**
     * 由字符串生成加密key
     *
     * @return
     */
    public static SecretKey generalKey() {
        try {
            // HS512 需要至少 512 bit 的密钥，使用 SHA-512 从固定口令派生稳定密钥。
            byte[] encodedKey = MessageDigest.getInstance("SHA-512")
                    .digest(TOKEN_ENCRY_KEY.getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(encodedKey);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-512", e);
        }
    }

    public static void main(String[] args) {
        String token = AppJwtUtil.getToken(5L,"李华","155");
        System.out.println(token);
        Jws<Claims> jws = AppJwtUtil.getJws(token);
        Claims claims = jws.getBody();
        int i = AppJwtUtil.verifyToken(claims);
        System.out.println(i);
        System.out.println(claims.get("id"));
        System.out.println(claims.get("name"));


    }

}
