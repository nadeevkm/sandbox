package org.sandbox

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AuthSystemTest {
    private val subj = AuthSystem()

    @BeforeEach
    fun setUp(){
        subj.register("User1", "user1pass");
    }

    @Test
    fun `should register user by name`() {
        subj.register("User2", "user2pass");

        val (token, permissions) = subj.login("User2", "user2pass")
        Assertions.assertThat(JWTHelper.extractUsername(token)).isEqualTo("User2")
        Assertions.assertThat(permissions).contains(Permissions.READ)
    }

    @Test
    fun `should not register previously registered users`() {
        val ex = Assertions.catchThrowable {
            subj.register("User1", "user1pass");
        }
        Assertions.assertThat(ex).hasMessage("User with this name is already registered")
    }

    @Test
    fun `should not login users with wrong pass`() {
        val ex = Assertions.catchThrowable {
            subj.login("User1", "wrongpass");
        }
        Assertions.assertThat(ex).hasMessage("User name or password is incorrect")
    }

    @Test
    fun `should successfully login user by token`(){
        val (token, _) = subj.login("User1", "user1pass")
        val permissions = subj.loginByToken(token, "User1")

        Assertions.assertThat(permissions).containsOnly(Permissions.READ)
    }
}