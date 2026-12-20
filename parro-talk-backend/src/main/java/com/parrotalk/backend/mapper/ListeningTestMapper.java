package com.parrotalk.backend.mapper;

import com.parrotalk.backend.dto.listening.ListeningTestSummaryDto;
import com.parrotalk.backend.entity.ListeningTest;
import org.apache.commons.lang3.StringUtils;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.Arrays;
import java.util.List;

@Mapper(componentModel = "spring")
public interface ListeningTestMapper {

    @Mapping(target = "questionTypeTags", expression = "java(parseTagsList(test.getQuestionTypeTags()))")
    ListeningTestSummaryDto toSummaryDto(ListeningTest test);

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
