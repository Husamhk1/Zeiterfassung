package timesheet.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import timesheet.auth.ForbiddenException;
import timesheet.auth.TooManyAttemptsException;
import timesheet.auth.UnauthorizedException;
import timesheet.dao.ConflictException;
import timesheet.model.OverlapException;
import timesheet.web.Dtos.ErrorDto;

/** Wandelt Exceptions in verständliche JSON-Fehlermeldungen um: {"message": "..."} */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Ungültige Eingaben, z. B. Ende vor Start oder leerer Name. */
    @ExceptionHandler({IllegalArgumentException.class, NullPointerException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDto badRequest(RuntimeException e) {
        return new ErrorDto(e.getMessage());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDto unreadable(Exception e) {
        return new ErrorDto("Ungültige Anfrage: Daten konnten nicht gelesen werden");
    }

    @ExceptionHandler(UnauthorizedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ErrorDto unauthorized(UnauthorizedException e) {
        return new ErrorDto(e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ErrorDto forbidden(ForbiddenException e) {
        return new ErrorDto(e.getMessage());
    }

    @ExceptionHandler(TooManyAttemptsException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public ErrorDto tooMany(TooManyAttemptsException e) {
        return new ErrorDto(e.getMessage());
    }

    /** Zeitbuchung überschneidet sich mit einer vorhandenen Buchung. */
    @ExceptionHandler(OverlapException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorDto overlap(OverlapException e) {
        return new ErrorDto(e.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorDto notFound(NotFoundException e) {
        return new ErrorDto(e.getMessage());
    }

    /** Konflikte mit vorhandenen Daten, z. B. doppelte E-Mail oder Löschen eines Mitarbeiters mit Buchungen. */
    @ExceptionHandler(ConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorDto conflict(ConflictException e) {
        LOGGER.info("Konflikt: {} ({})", e.getMessage(), e.getCause() == null ? "-" : e.getCause().getMessage());
        return new ErrorDto(e.getMessage());
    }

    /** Unerwarteter Datenbankfehler: Details nur ins Log, nicht an den Browser. */
    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ErrorDto databaseError(DataAccessException e) {
        LOGGER.error("Datenbankfehler", e);
        return new ErrorDto("Datenbankfehler – bitte später erneut versuchen");
    }
}
