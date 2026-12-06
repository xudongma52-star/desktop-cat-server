package com.desktopcat.server.wiki;

import com.desktopcat.server.wiki.WikiModels.*;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WikiTokenDao {
    @Select("SELECT token_id::text, name, project, token_prefix, created_at, expires_at, revoked_at, library_wide, writable FROM integration_token WHERE user_id=#{userId} ORDER BY created_at DESC")
    List<TokenRow> list(@Param("userId") long userId);

    @Insert("INSERT INTO integration_token(token_id,user_id,name,project,token_hash,token_prefix,expires_at,library_wide,writable) VALUES(#{id}::uuid,#{userId},#{name},#{project},#{hash},#{prefix},#{expiresAt},#{libraryWide},#{writable})")
    int insert(@Param("id") String id, @Param("userId") long userId, @Param("name") String name,
            @Param("project") String project, @Param("hash") String hash, @Param("prefix") String prefix,
            @Param("expiresAt") Instant expiresAt, @Param("libraryWide") boolean libraryWide, @Param("writable") boolean writable);

    @Select("SELECT t.user_id,t.project,t.token_id::text,t.library_wide,t.writable FROM integration_token t JOIN app_user u ON u.user_id=t.user_id WHERE t.token_hash=#{hash} AND t.revoked_at IS NULL AND t.expires_at>CURRENT_TIMESTAMP AND u.status='ACTIVE'")
    Access authenticate(@Param("hash") String hash);

    @Update("UPDATE integration_token SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=#{userId} AND token_id=#{id}::uuid AND revoked_at IS NULL")
    int revoke(@Param("userId") long userId, @Param("id") String id);
}
