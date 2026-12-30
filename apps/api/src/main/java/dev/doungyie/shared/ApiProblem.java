package dev.doungyie.shared;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

public class ApiProblem extends RuntimeException {
    private final int status;

    public ApiProblem(int status, String code) {
        super(code);
        this.status = status;
    }

    public static ApiProblem missing() { return new ApiProblem(404, "NOT_FOUND"); }
    public static ApiProblem invalid() { return new ApiProblem(400, "INVALID_REQUEST"); }
    public static ApiProblem conflict() { return new ApiProblem(409, "CONFLICT"); }

    public static void page(long after, int limit) {
        if (after < 0 || limit < 1 || limit > 100) throw invalid();
    }

    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(ApiProblem.class)
        ResponseEntity<Map<String, String>> error(ApiProblem problem) {
            var response = ResponseEntity.status(problem.status);
            if (problem.status == 429) response.header("Retry-After", "900");
            return response.body(Map.of("code", problem.getMessage(), "requestId", UUID.randomUUID().toString()));
        }

        @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class})
        ResponseEntity<Map<String, String>> invalidRequest() {
            return error(invalid());
        }
    }
}
