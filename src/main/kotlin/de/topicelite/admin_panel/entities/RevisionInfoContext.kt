package de.topicelite.admin_panel.entities

object RevisionInfoContext {
    private val currentUser = ThreadLocal<User?>()
    fun setCurrentUser(user: User) = currentUser.set(user)
    fun getCurrentUser(): User? = currentUser.get()
    fun clear() = currentUser.remove()
}
