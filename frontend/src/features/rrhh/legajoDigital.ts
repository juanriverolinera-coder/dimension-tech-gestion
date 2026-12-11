export const camposFicha = [
  ["nombreCompleto", "Nombre completo", 180], ["dni", "DNI", 16], ["cuil", "CUIL", 11],
  ["fechaNacimiento", "Fecha de nacimiento", 10, "date"], ["nacionalidad", "Nacionalidad", 100],
  ["estadoCivil", "Estado civil", 80], ["domicilioReal", "Domicilio real declarado (DDJJ)", 200],
  ["telefono", "Teléfono personal", 50, "tel"], ["email", "Correo electrónico personal", 254, "email"],
  ["contactoEmergencia", "Contacto de emergencia", 180], ["grupoFamiliar", "Grupo familiar a cargo", 1000],
  ["beneficiarios", "Beneficiarios del seguro de vida", 1000], ["cbu", "CBU", 22], ["banco", "Banco", 100],
  ["estudios", "Nivel de estudios", 100], ["titulos", "Títulos", 500], ["matricula", "Matrícula", 150],
  ["pluriempleo", "Declaración jurada de pluriempleo", 1000],
] as const;
export type FichaBase = Partial<Record<(typeof camposFicha)[number][0], string | null>>;

export const carpetas = {
  INGRESO: { nombre: "Ingreso y Contratación", tipos: ["Alta temprana ARCA/AFIP", "Contrato de trabajo",
    "CCT y categoría", "Puesto y jornada", "Examen preocupacional", "DDJJ de salud", "ART", "Obra social",
    "Sindicato", "Entrega de ropa y EPP", "DDJJ de domicilio", "DDJJ de pluriempleo", "Otro documento"] },
  DESARROLLO: { nombre: "Desarrollo Laboral", tipos: ["Recibo de sueldo", "Asistencia", "Licencia",
    "Vacaciones", "Cambio de puesto", "Cambio de remuneración", "Capacitación", "Evaluación", "Sanción", "Otro documento"] },
  EGRESO: { nombre: "Egreso", tipos: ["Telegrama", "Carta documento", "Acuerdo", "Baja ARCA", "Liquidación final",
    "Examen de egreso", "Certificación Art. 80 LCT", "Otro documento"] },
} as const;
export type Carpeta = keyof typeof carpetas;
