package com.banfieldpatin.backend.lbf;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/** Recorre una imagen PNG o JPG sin decodificarla, para encontrar lo que no se ve en la planilla. */
final class ImagenIncrustada {

	enum Estado {
		LIMPIA, INVALIDA,
		/** Autor, lugar, comentarios, miniaturas. */
		CON_METADATOS,
		/** Sigue después de su final. */
		CON_SOBRANTE
	}

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n' };
	/** Los que definen cómo se dibuja. */
	private static final Set<String> TRAMOS_PNG = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "bKGD",
			"pHYs", "hIST", "sPLT", "tIME");
	private static final int LARGO_JFIF_SIN_MINIATURA = 16;
	private static final int LARGO_ADOBE = 14;

	private ImagenIncrustada() {
	}

	static Estado revisar(byte[] imagen) {
		try {
			if (Arrays.equals(imagen, 0, Math.min(PNG.length, imagen.length), PNG, 0, PNG.length)) {
				return png(ByteBuffer.wrap(imagen).position(PNG.length));
			}
			return imagen.length > 3 && u(imagen[0]) == 0xff && u(imagen[1]) == 0xd8 ? jpg(imagen) : Estado.INVALIDA;
		} catch (ArithmeticException | IndexOutOfBoundsException | IllegalArgumentException | java.nio.BufferUnderflowException e) {
			return Estado.INVALIDA;
		}
	}

	private static Estado png(ByteBuffer datos) {
		boolean metadatos = false;
		while (true) {
			int largo = datos.getInt();
			byte[] tipo = new byte[4];
			datos.get(tipo);
			String nombre = new String(tipo, StandardCharsets.ISO_8859_1);
			if (largo < 0) {
				return Estado.INVALIDA;
			}
			// El contenido y su suma de comprobación.
			datos.position(Math.addExact(datos.position(), Math.addExact(largo, 4)));
			metadatos |= !TRAMOS_PNG.contains(nombre);
			if (nombre.equals("IEND")) {
				return metadatos ? Estado.CON_METADATOS : datos.hasRemaining() ? Estado.CON_SOBRANTE : Estado.LIMPIA;
			}
		}
	}

	private static Estado jpg(byte[] b) {
		boolean metadatos = false;
		int i = 2;
		while (true) {
			if (u(b[i]) != 0xff) {
				return Estado.INVALIDA;
			}
			int marca = u(b[i + 1]);
			if (marca == 0xff) {
				i++;
				continue;
			}
			if (marca == 0xd9) {
				return metadatos ? Estado.CON_METADATOS : i + 2 < b.length ? Estado.CON_SOBRANTE : Estado.LIMPIA;
			}
			int largo = u(b[i + 2]) << 8 | u(b[i + 3]);
			if (largo < 2 || marca < 0xc0 || marca >= 0xd0 && marca <= 0xd8) {
				return Estado.INVALIDA;
			}
			metadatos |= esMetadato(marca, b, i + 4, largo);
			i += 2 + largo;
			if (marca == 0xda) {
				// Los datos comprimidos: 0xFF seguido de 0 o de un reinicio no es una marca.
				while (u(b[i]) != 0xff || u(b[i + 1]) == 0 || u(b[i + 1]) >= 0xd0 && u(b[i + 1]) <= 0xd7) {
					i++;
				}
			}
		}
	}

	private static boolean esMetadato(int marca, byte[] b, int desde, int largo) {
		return switch (marca) {
			case 0xe0 -> largo != LARGO_JFIF_SIN_MINIATURA;
			// Solo el perfil de color.
			case 0xe2 -> !new String(b, desde, Math.min(11, largo - 2), StandardCharsets.ISO_8859_1).equals("ICC_PROFILE");
			// El tramo de Adobe dice cómo leer los colores: tiene un largo fijo.
			case 0xee -> largo != LARGO_ADOBE || !new String(b, desde, 5, StandardCharsets.ISO_8859_1).equals("Adobe");
			default -> marca > 0xe0;
		};
	}

	private static int u(byte b) {
		return b & 0xff;
	}
}
