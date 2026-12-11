package com.parrotalk.backend.mapper;

import com.parrotalk.backend.dto.reading.ReadingTestSummaryDto;
import com.parrotalk.backend.entity.ReadingTest;
import org.apache.commons.lang3.StringUtils;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.Arrays;
import java.util.List;

/**
 * MapStruct mapper for {@link ReadingTest} entities and DTOs.
 *
 * @author MinhTuMTN
 */
@Mapper(componentModel = "spring")
public interface ReadingTestMapper {

    /**
     * Converts a {@link ReadingTest} entity into a {@link ReadingTestSummaryDto}.
     *
     * @param test reading test entity
     * @return summary DTO
     */
    @Mapping(target = "questionTypeTags", expression = "java(parseTagsList(test.getQuestionTypeTags()))")
    ReadingTestSummaryDto toSummaryDto(ReadingTest test);

    /**
     * Splits a comma-separated question type tag string into a trimmed list.
     *
     * @param tags comma-separated tag string
     * @return list of non-blank tags
     */
    default List<String> parseTagsList(String tags) {
        if (StringUtils.isBlank(tags)) {
            return List.of();
        }
        return Arrays.stream(tags.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .toList();
    }
}
