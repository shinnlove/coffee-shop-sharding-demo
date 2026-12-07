package com.example.coffee.api;

import com.example.coffee.domain.SaleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 只把稳定的业务码交给调用方；短暂锁竞争允许使用相同请求键重试。 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(SaleException.class)
    public ResponseEntity<ErrorBody> business(SaleException ex) {
        return error(ex.getCode());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, ServletRequestBindingException.class,
                       MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorBody> invalidInput(Exception ex) {
        return error(SaleException.Code.INVALID_REQUEST);
    }

    @ExceptionHandler({TransientDataAccessException.class, CannotGetJdbcConnectionException.class})
    public ResponseEntity<ErrorBody> temporarilyBusy(Exception ex) {
        LOG.warn("暂时无法完成数据库操作", ex);
        return error(SaleException.Code.RETRY_LATER);
    }

    private static ResponseEntity<ErrorBody> error(SaleException.Code code) {
        return ResponseEntity.status(code.httpStatus).body(new ErrorBody(code.name(), code.message));
    }

    public static final class ErrorBody {
        public final String code;
        public final String message;

        private ErrorBody(String code, String message) {
            this.code = code;
            this.message = message;
        }
    }
}
