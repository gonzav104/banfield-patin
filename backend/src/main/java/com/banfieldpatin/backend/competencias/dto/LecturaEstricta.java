package com.banfieldpatin.backend.competencias.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import com.banfieldpatin.backend.competencias.RespuestaFamilia;
import com.banfieldpatin.backend.competencias.TipoCompetencia;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Lectura estricta de los campos de una competencia: solo cadenas JSON. Jackson por defecto convierte números en enums y
 * fechas ({@code 0} sería APM, {@code [2027,5,10]} una fecha); eso es un cuerpo ilegible (400 SOLICITUD_INVALIDA, sin eco).
 */
final class LecturaEstricta {

	private LecturaEstricta() {
	}

	/** Valor de la cadena, o el rechazo estándar de Jackson para cualquier otro token o formato. */
	private static <T> T leer(JsonParser parser, DeserializationContext contexto, Class<T> tipo,
			java.util.function.Function<String, T> conversor) {
		if (parser.currentToken() == JsonToken.VALUE_STRING) {
			try {
				return conversor.apply(parser.getString());
			} catch (IllegalArgumentException | DateTimeParseException ignorada) {
				// Mismo error saneado que un tipo equivocado.
			}
		}
		return tipo.cast(contexto.handleUnexpectedToken(tipo, parser));
	}

	static final class Tipo extends ValueDeserializer<TipoCompetencia> {
		@Override
		public TipoCompetencia deserialize(JsonParser parser, DeserializationContext contexto) {
			return leer(parser, contexto, TipoCompetencia.class, TipoCompetencia::valueOf);
		}
	}

	static final class Respuesta extends ValueDeserializer<RespuestaFamilia> {
		@Override
		public RespuestaFamilia deserialize(JsonParser parser, DeserializationContext contexto) {
			return leer(parser, contexto, RespuestaFamilia.class, RespuestaFamilia::valueOf);
		}
	}

	static final class Fecha extends ValueDeserializer<LocalDate> {
		@Override
		public LocalDate deserialize(JsonParser parser, DeserializationContext contexto) {
			return leer(parser, contexto, LocalDate.class, LocalDate::parse);
		}
	}

	/** ISO-8601 con desplazamiento obligatorio ({@code Z} o {@code -03:00}): sin zona, el instante sería ambiguo. */
	static final class Instante extends ValueDeserializer<Instant> {
		@Override
		public Instant deserialize(JsonParser parser, DeserializationContext contexto) {
			return leer(parser, contexto, Instant.class, v -> OffsetDateTime.parse(v).toInstant());
		}
	}
}
