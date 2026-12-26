package vn.utc.learning;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
class DependencyErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail businessError(ResponseStatusException error) {
        return ProblemDetail.forStatusAndDetail(error.getStatusCode(),
            error.getReason() == null ? "Không thể thực hiện thao tác" : error.getReason());
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class})
    ProblemDetail invalidInput(Exception error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Dữ liệu nhập thiếu hoặc sai định dạng");
    }
    @ExceptionHandler(RestClientException.class)
    ProblemDetail dependencyFailure(RestClientException error) {
        if (error instanceof RestClientResponseException response && response.getStatusCode().value()==404) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,"Không tìm thấy dữ liệu liên quan");
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,"Dịch vụ phụ thuộc chưa sẵn sàng");
    }
}
