package com.desktopcat.server.catprofile.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatProfileDao {
    CatProfileDO selectPrimaryProfile();

    int updateOutfit(@Param("profileId") long profileId, @Param("outfitId") String outfitId,
                    @Param("version") int version);

    int updatePrimaryName(
            @Param("profileId") long profileId,
            @Param("catName") String catName,
            @Param("version") int version);
}
