package fr.propilote;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class) ResponseEntity<ProblemDetail> known(ResponseStatusException ex) {
        ProblemDetail p=ProblemDetail.forStatusAndDetail(ex.getStatusCode(),ex.getReason()==null?"Erreur de requête":ex.getReason()); return ResponseEntity.status(ex.getStatusCode()).body(p);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class) ResponseEntity<ProblemDetail> invalid(MethodArgumentNotValidException ex) {
        ProblemDetail p=ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,"Données invalides");
        p.setProperty("errors",ex.getBindingResult().getFieldErrors().stream().map(e -> java.util.Map.of("field",e.getField(),"message",e.getDefaultMessage()==null?"Valeur invalide":e.getDefaultMessage())).toList());
        return ResponseEntity.badRequest().body(p);
    }
    @ExceptionHandler(Exception.class) ResponseEntity<ProblemDetail> unexpected(Exception ex) {
        return ResponseEntity.status(500).body(ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,"Erreur interne"));
    }
}
