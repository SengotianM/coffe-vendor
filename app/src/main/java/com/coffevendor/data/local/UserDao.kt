package com.coffevendor.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    @Query("SELECT * FROM users WHERE userId = :userId LIMIT 1")
    suspend fun getUserByUserId(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE mobileNumber = :mobileNumber LIMIT 1")
    suspend fun getUserByMobile(mobileNumber: String): UserEntity?

    @Query("SELECT * FROM users WHERE isLoggedIn = 1 LIMIT 1")
    suspend fun getLoggedInUser(): UserEntity?

    @Query("SELECT * FROM users WHERE isLoggedIn = 1 LIMIT 1")
    fun getLoggedInUserFlow(): Flow<UserEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(user: UserEntity)

    @Update
    suspend fun update(user: UserEntity)

    @Query("UPDATE users SET isLoggedIn = :isLoggedIn WHERE userId = :userId")
    suspend fun updateLoginStatus(userId: String, isLoggedIn: Boolean)

    @Query("UPDATE users SET isBiometricEnabled = :enabled WHERE userId = :userId")
    suspend fun updateBiometricStatus(userId: String, enabled: Boolean)

    @Query("UPDATE users SET photoUri = :photoUri WHERE userId = :userId")
    suspend fun updatePhoto(userId: String, photoUri: String)

    @Query("UPDATE users SET favoriteBeverages = :favorites WHERE userId = :userId")
    suspend fun updateFavorites(userId: String, favorites: String)

    @Query("UPDATE users SET accessToken = :accessToken, accessTokenExpiry = :accessTokenExpiry WHERE userId = :userId")
    suspend fun updateTokens(userId: String, accessToken: String, accessTokenExpiry: Long)

    @Query("DELETE FROM users")
    suspend fun deleteAll()
}
