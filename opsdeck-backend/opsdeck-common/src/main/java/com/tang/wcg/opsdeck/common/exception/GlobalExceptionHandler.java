package com.tang.wcg.opsdeck.common.exception;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.common.result.ResultCode;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：业务异常与可预期的参数问题返回 HTTP 200 + 错误码；其余返回 HTTP 500 + 50000。
 * 不打印含凭证的请求体，未知异常只打印堆栈与追踪号。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        log.warn("业务异常 code={} msg={}", e.getCode(), e.getMessage());
        return Result.fail(e.getCode(), e.getMessage()).withTraceId(TraceIds.current());
    }

    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class, BindException.class})
    public Result<Void> handleValidation(BindException e) {
        FieldError error = e.getBindingResult().getFieldError();
        String detail = error == null ? "参数校验失败"
                : error.getField() + " " + error.getDefaultMessage();
        return Result.fail(ResultCode.PARAM_ERROR, detail).withTraceId(TraceIds.current());
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public Result<Void> handleMethodValidation(HandlerMethodValidationException e) {
        String detail = e.getAllErrors().stream()
                .findFirst()
                .map(err -> err.getDefaultMessage() == null ? "参数校验失败" : err.getDefaultMessage())
                .orElse("参数校验失败");
        return Result.fail(ResultCode.PARAM_ERROR, detail).withTraceId(TraceIds.current());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public Result<Void> handleConstraint(ConstraintViolationException e) {
        String detail = e.getConstraintViolations().stream()
                .findFirst()
                .map(v -> v.getMessage())
                .orElse("参数校验失败");
        return Result.fail(ResultCode.PARAM_ERROR, detail).withTraceId(TraceIds.current());
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
            TypeMismatchException.class, HttpMessageNotReadableException.class,
            HttpMediaTypeNotSupportedException.class})
    public Result<Void> handleBadRequest(Exception e) {
        return Result.fail(ResultCode.PARAM_ERROR, "请求参数不正确").withTraceId(TraceIds.current());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public Result<Void> handleNotFound(NoResourceFoundException e) {
        return Result.fail(ResultCode.API_NOT_FOUND).withTraceId(TraceIds.current());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return Result.fail(ResultCode.METHOD_NOT_ALLOWED).withTraceId(TraceIds.current());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleUploadSize(MaxUploadSizeExceededException e) {
        return Result.fail(ResultCode.UPLOAD_TOO_LARGE).withTraceId(TraceIds.current());
    }

    /** 线程池队列满时抛出，对应技术设计 11.1「队列满时拒绝并返回系统繁忙」。 */
    @ExceptionHandler(TaskRejectedException.class)
    public Result<Void> handleTaskRejected(TaskRejectedException e) {
        log.warn("系统繁忙，任务被拒绝: {}", e.getMessage());
        return Result.fail(ResultCode.SYSTEM_BUSY).withTraceId(TraceIds.current());
    }

    @ExceptionHandler(Throwable.class)
    public Result<Void> handleUnknown(Throwable e) {
        String traceId = TraceIds.current();
        log.error("未捕获异常 traceId={}", traceId, e);
        return Result.fail(ResultCode.SYSTEM_ERROR).withTraceId(traceId);
    }
}
