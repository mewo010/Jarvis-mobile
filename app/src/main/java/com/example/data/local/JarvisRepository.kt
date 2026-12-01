package com.example.data.local

import kotlinx.coroutines.flow.Flow

class JarvisRepository(
    private val projectDao: ProjectDao,
    private val taskDao: TaskDao,
    private val memoryDao: MemoryDao,
    private val chatDao: ChatDao,
    private val settingsDataStore: SettingsDataStore
) {
    val allProjectsWithFiles: Flow<List<ProjectWithFiles>> = projectDao.observeAllProjectsWithFiles()
    val allFiles: Flow<List<ProjectFileEntity>> = projectDao.observeAllFiles()
    val allTasksWithSteps: Flow<List<TaskWithSteps>> = taskDao.observeAllTasksWithSteps()
    val allMemories: Flow<List<MemoryEntity>> = memoryDao.observeAllMemories()
    val chatMessages: Flow<List<ChatMessageEntity>> = chatDao.observeAllMessages()
    val preferences: Flow<JarvisPreferences> = settingsDataStore.preferencesFlow

    suspend fun getEnabledMemories(): List<MemoryEntity> = memoryDao.getEnabledMemoriesSnapshot()
    suspend fun getChatSnapshot(): List<ChatMessageEntity> = chatDao.getMessagesSnapshot()
    suspend fun getAllProjectsSnapshot(): List<ProjectWithFiles> = projectDao.getAllProjectsSnapshot()

    suspend fun createProjectWithFiles(
        project: ProjectEntity,
        files: List<ProjectFileEntity>
    ): Long {
        val projectId = projectDao.insertProject(project)
        val attached = files.map { it.copy(projectId = projectId) }
        projectDao.insertFiles(attached)
        return projectId
    }

    suspend fun saveFile(file: ProjectFileEntity): Long {
        val now = System.currentTimeMillis()
        return projectDao.insertFile(file.copy(updatedAt = now))
    }

    suspend fun updateFileContent(file: ProjectFileEntity, newContent: String) {
        val now = System.currentTimeMillis()
        projectDao.updateFile(file.copy(content = newContent, updatedAt = now))
    }

    suspend fun deleteFile(fileId: Long) = projectDao.deleteFileById(fileId)
    suspend fun deleteProject(projectId: Long) = projectDao.deleteProjectById(projectId)

    suspend fun createTaskWithSteps(task: TaskEntity, stepDescriptions: List<String>): Long {
        val taskId = taskDao.insertTask(task)
        val steps = stepDescriptions.mapIndexed { index, desc ->
            TaskStepEntity(
                taskId = taskId,
                stepOrder = index + 1,
                description = desc,
                isCompleted = false
            )
        }
        taskDao.insertSteps(steps)
        return taskId
    }

    suspend fun getTaskWithSteps(taskId: Long): TaskWithSteps? = taskDao.getTaskWithSteps(taskId)

    suspend fun updateTask(task: TaskEntity) {
        taskDao.updateTask(task.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun toggleTaskStep(step: TaskStepEntity) {
        taskDao.updateStep(step.copy(isCompleted = !step.isCompleted))
    }

    suspend fun markAllTaskStepsCompleted(steps: List<TaskStepEntity>) {
        steps.forEach { taskDao.updateStep(it.copy(isCompleted = true)) }
    }

    suspend fun deleteTask(taskId: Long) = taskDao.deleteTaskById(taskId)

    suspend fun saveMemory(memory: MemoryEntity): Long {
        return memoryDao.insertMemory(memory.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun updateMemory(memory: MemoryEntity) {
        memoryDao.updateMemory(memory.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteMemory(memoryId: Long) = memoryDao.deleteMemoryById(memoryId)

    suspend fun insertChatMessage(message: ChatMessageEntity): Long = chatDao.insertMessage(message)
    suspend fun updateChatMessage(message: ChatMessageEntity) = chatDao.updateMessage(message)
    suspend fun clearChatHistory() = chatDao.clearAllMessages()

    suspend fun setSelectedModel(modelId: String) = settingsDataStore.setSelectedModel(modelId)
    suspend fun setSpeechRate(rate: Float) = settingsDataStore.setSpeechRate(rate)
    suspend fun setSpeechPitch(pitch: Float) = settingsDataStore.setSpeechPitch(pitch)
    suspend fun setPreferredVoice(voiceName: String) = settingsDataStore.setPreferredVoice(voiceName)
    suspend fun setAutoSpeak(enabled: Boolean) = settingsDataStore.setAutoSpeak(enabled)
    suspend fun setFollowSpeechLanguage(enabled: Boolean) = settingsDataStore.setFollowSpeechLanguage(enabled)
    suspend fun setHandsFreeVoiceLoop(enabled: Boolean) = settingsDataStore.setHandsFreeVoiceLoop(enabled)
    suspend fun setSpeechLocaleTag(localeTag: String) = settingsDataStore.setSpeechLocaleTag(localeTag)
    suspend fun setLiveVoiceName(voiceName: String) = settingsDataStore.setLiveVoiceName(voiceName)
    suspend fun setLiveModelId(modelId: String) = settingsDataStore.setLiveModelId(modelId)
    suspend fun setUseLiveVoiceMode(enabled: Boolean) = settingsDataStore.setUseLiveVoiceMode(enabled)
    suspend fun setUpdateRepoSlug(repoSlug: String) = settingsDataStore.setUpdateRepoSlug(repoSlug)
    suspend fun setAutoCheckUpdates(enabled: Boolean) = settingsDataStore.setAutoCheckUpdates(enabled)
    suspend fun setTtsEngine(engine: String) = settingsDataStore.setTtsEngine(engine)
    suspend fun setPiperModelStatus(downloaded: Boolean, bytesOnDisk: Long) =
        settingsDataStore.setPiperModelStatus(downloaded, bytesOnDisk)
}
