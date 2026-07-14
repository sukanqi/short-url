package com.example.shorturl.mapper;

import com.example.shorturl.entity.UrlMapping;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UrlMappingMapper {

    int insert(UrlMapping urlMapping);

    UrlMapping findByShortCode(@Param("shortCode") String shortCode);

    List<UrlMapping> findExpiredUrls(@Param("now") LocalDateTime now);

    int deleteById(@Param("id") Long id);

    int incrementAccessCount(@Param("id") Long id);

    List<String> findAllShortCodes();
}
