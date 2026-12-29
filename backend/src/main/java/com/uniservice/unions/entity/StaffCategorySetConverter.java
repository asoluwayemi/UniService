package com.uniservice.unions.entity;

import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Stores a set of staff categories as a comma-separated list, e.g. "ACADEMIC,NON_ACADEMIC". */
@Converter
public class StaffCategorySetConverter implements AttributeConverter<Set<StaffCategory>, String> {

    @Override
    public String convertToDatabaseColumn(Set<StaffCategory> categories) {
        if (categories == null) return "";
        return categories.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public Set<StaffCategory> convertToEntityAttribute(String value) {
        Set<StaffCategory> out = EnumSet.noneOf(StaffCategory.class);
        if (value == null || value.isBlank()) return out;
        Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(s -> {
            try {
                out.add(StaffCategory.valueOf(s));
            } catch (IllegalArgumentException ignored) {
                // a category that no longer exists is dropped
            }
        });
        return out;
    }
}
