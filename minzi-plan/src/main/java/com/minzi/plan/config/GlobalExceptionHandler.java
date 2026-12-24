package com.minzi.plan.config;

import com.minzi.common.core.query.R;
import com.minzi.common.exception.BaseRuntimeException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(BaseRuntimeException.class)
    public ResponseEntity<R> handleBusinessException(BaseRuntimeException ex) {
        log.warn("业务校验失败：{}", ex.getMessage());
        return new ResponseEntity<>(R.error(500, ex.getMessage()), HttpStatus.OK);
    }

    // 捕获所有异常
    @ExceptionHandler(Exception.class)
    public ResponseEntity<R> handleAllExceptions(Exception ex) {
        log.error("接口发生未预期异常", ex);
        // 不把 SQL、堆栈、类路径等内部信息返回给客户端。
        return new ResponseEntity<>(R.error(500, "服务器内部错误，请稍后重试"), HttpStatus.OK);
    }
}
