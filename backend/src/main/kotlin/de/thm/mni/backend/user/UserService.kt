package de.thm.mni.backend.user

import org.springframework.stereotype.Service
import java.util.UUID

@Service
class UserService(
    private val userRepository: UserRepository,
) {
    fun createUser(user: User): User = userRepository.save(user)

    fun getUserById(id: UUID): User? = userRepository.findById(id).orElse(null)

    fun existsUserByEmail(email: String): Boolean = userRepository.existsUserByEmail(email)

    fun getUserByEmail(email: String): User? = userRepository.findUserByEmailIgnoreCase(email)

    fun getAllUsers(): List<User> = userRepository.findAll().toList()

    fun updateUser(
        id: UUID,
        updatedUser: User,
    ): User {
        updatedUser.id = id
        return userRepository.save(updatedUser)
    }

    fun deleteUser(id: UUID) {
        userRepository.deleteById(id)
    }
}
