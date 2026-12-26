package com.banfieldpatin.backend.lbf;

import java.util.regex.Pattern;

/** Datos que se reconocen por su forma. Un nombre no tiene forma propia: esos quedan como aviso para que los mire una persona. */
final class DatoPersonal {

	/** Los documentos argentinos tienen siete u ocho cifras. */
	private static final double PRIMER_DOCUMENTO = 1_000_000;
	private static final Pattern CORREO = Pattern.compile("[\\p{L}\\p{N}._%+-]{1,64}@[\\p{L}\\p{N}-]{1,63}\\.[\\p{L}]{2,}");
	/** Sin «\b»: con miles de signos combinados, Java retrocede por todos en cada posición. */
	private static final Pattern RUTA = Pattern.compile("(?i)(?<![\\p{L}\\p{M}\\p{N}])[a-z]:(\\\\|/(?!/))|[a-z]:\\\\[\\p{L}\\p{N}_]|\\\\\\\\[\\p{L}\\p{N}]|/(users|home)/|file:");
	private static final Pattern CARPETA_PROPIA = Pattern.compile("(?i)[\\\\/](users|home|usuarios)[\\\\/]");
	private static final Pattern DOCUMENTO = Pattern.compile("(?<!\\p{N})(?<!\\p{N}\\.)\\p{N}{1,2}\\.\\p{N}{3}\\.\\p{N}{3}(?!\\p{N})|(?<!\\p{N})\\p{N}{7,}(?!\\p{N})");
	private static final Pattern TELEFONO = Pattern.compile("(?<!\\p{N})(\\+?54[ -]?)?(9[ -]?)?(0?11|15)[ -]?\\p{N}{4}[ -]?\\p{N}{4}(?!\\p{N})");

	private DatoPersonal() {
	}

	static boolean enTexto(String texto) {
		return esUsuarioORuta(texto) || DOCUMENTO.matcher(texto).find() || TELEFONO.matcher(texto).find();
	}

	static boolean esUsuarioORuta(String texto) {
		return texto.indexOf('@') >= 0 && CORREO.matcher(texto).find() || RUTA.matcher(texto).find();
	}

	/** Más acotado: una impresora de red también se nombra con una carpeta. */
	static boolean esUsuario(String texto) {
		return texto.indexOf('@') >= 0 && CORREO.matcher(texto).find() || CARPETA_PROPIA.matcher(texto).find();
	}

	static boolean esNumeroDeDocumento(double numero) {
		return Math.abs(numero) >= PRIMER_DOCUMENTO;
	}
}
