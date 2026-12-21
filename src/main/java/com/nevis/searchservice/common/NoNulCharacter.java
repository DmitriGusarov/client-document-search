package com.nevis.searchservice.common;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.OverridesAttribute;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Rejects U+0000 in request text: Postgres text cannot store it, so it would otherwise fail in the
 * database as a 500 (DECISIONS.md, "Length limits and NUL in request fields").
 */
@Pattern(regexp = "[^\\x00]*")
@ReportAsSingleViolation
@Constraint(validatedBy = {})
@Target({FIELD, PARAMETER, RECORD_COMPONENT, TYPE_USE})
@Retention(RUNTIME)
public @interface NoNulCharacter {

  @OverridesAttribute(constraint = Pattern.class, name = "message")
  String message() default "must not contain the NUL character (U+0000)";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
