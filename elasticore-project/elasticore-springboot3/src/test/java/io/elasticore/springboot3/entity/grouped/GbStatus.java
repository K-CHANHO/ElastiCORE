package io.elasticore.springboot3.entity.grouped;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** An order's status, stored as a code that is neither its name nor its ordinal (an enum's @db(code)). */
public enum GbStatus {
    PLACED("P"),
    SHIPPED("S"),
    CANCELLED("C");

    private final String code;

    GbStatus(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static GbStatus fromCode(String code) {
        for (GbStatus status : values()) {
            if (status.code.equals(code)) return status;
        }
        throw new IllegalArgumentException("Unknown GbStatus code: " + code);
    }

    /** The column holds the code, as the generated enum's EntityConverter writes it. */
    @Converter
    public static class EntityConverter implements AttributeConverter<GbStatus, String> {
        @Override
        public String convertToDatabaseColumn(GbStatus status) {
            return status == null ? null : status.getCode();
        }

        @Override
        public GbStatus convertToEntityAttribute(String code) {
            return code == null ? null : fromCode(code);
        }
    }
}
