package com.company.aireportbot.entity;

import com.company.aireportbot.domain.DepartmentSummary;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.List;

@Converter
public class DepartmentListConverter implements AttributeConverter<List<DepartmentSummary>, String> {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<DepartmentSummary>> DEPARTMENT_LIST = new TypeReference<>() { };

    @Override
    public String convertToDatabaseColumn(List<DepartmentSummary> departments) {
        try {
            return OBJECT_MAPPER.writeValueAsString(departments == null ? List.of() : departments);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Unable to serialize departments", ex);
        }
    }

    @Override
    public List<DepartmentSummary> convertToEntityAttribute(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return List.copyOf(OBJECT_MAPPER.readValue(json, DEPARTMENT_LIST));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Unable to deserialize departments", ex);
        }
    }
}
