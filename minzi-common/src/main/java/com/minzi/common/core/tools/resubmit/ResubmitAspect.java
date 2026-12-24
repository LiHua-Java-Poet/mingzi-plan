package com.minzi.common.core.tools.resubmit;

import com.minzi.common.core.query.R;
import jakarta.annotation.Resource;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.UUID;

@Aspect
@Component
public class ResubmitAspect {

    private static final Duration LOCK_WAIT = Duration.ofSeconds(3);
    private static final Duration LOCK_TTL = Duration.ofSeconds(10);
    private static final long RETRY_INTERVAL_MILLIS = 50L;

    @Resource
    private RedisTemplate<String, String> stringRedisTemplate;

    @Pointcut("@annotation(com.minzi.common.core.tools.resubmit.Resubmit)")
    public void autoFillPointCut() {
    }

    @Around("autoFillPointCut()")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        Resubmit resubmit = method.getAnnotation(Resubmit.class);
        Class<?> voClass = resubmit.voClass();

        Object[] args = joinPoint.getArgs();
        Object targetArg = null;
        for (Object arg : args) {
            if (voClass.isInstance(arg)) {
                targetArg = arg;
                break;
            }
        }
        if (targetArg == null) return joinPoint.proceed();

        Field nameField;
        try {
            nameField = voClass.getDeclaredField("uniqueCode");
        } catch (NoSuchFieldException e) {
            return joinPoint.proceed();
        }
        nameField.setAccessible(true);
        Object uniqueCode = nameField.get(targetArg);
        R.dataParamsAssert(uniqueCode == null, "校验码不能为空");

        String codeStr = uniqueCode.toString();
        String lockKey = "resubmit:lock:" + codeStr;
        String lockValue = UUID.randomUUID().toString();
        // 使用 Redis SET NX EX 原子加锁，等待时间、租约时间和原实现保持一致。
        boolean locked = acquireLock(lockKey, lockValue);
        R.dataParamsAssert(!locked, "操作过于频繁，请稍后再试");
        try {
            ValueOperations<String, String> valueOperations = stringRedisTemplate.opsForValue();
            String value = valueOperations.get(codeStr);
            stringRedisTemplate.delete(codeStr);
            R.dataParamsAssert(value == null, "请不要重复提交");
            return joinPoint.proceed();
        } finally {
            releaseLock(lockKey, lockValue);
        }
    }

    private boolean acquireLock(String lockKey, String lockValue) {
        long deadline = System.nanoTime() + LOCK_WAIT.toNanos();
        do {
            Boolean acquired = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, lockValue, LOCK_TTL);
            if (Boolean.TRUE.equals(acquired)) return true;
            try {
                Thread.sleep(RETRY_INTERVAL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        } while (System.nanoTime() < deadline);
        return false;
    }

    private void releaseLock(String lockKey, String lockValue) {
        // 只释放本次请求持有的锁，避免锁过期后误删其他请求的锁。
        String currentValue = stringRedisTemplate.opsForValue().get(lockKey);
        if (lockValue.equals(currentValue)) stringRedisTemplate.delete(lockKey);
    }
}
