package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskBoardTest {
    @Test
    fun visibleSortsActivePriorityBeforeDone() {
        val done = CoordinationTask(
            title = "Selesai", target = AccountSlot.MUSE_WORKER, message = "x",
            status = TaskStatus.DONE, priority = TaskPriority.HIGH, createdAtMillis = 30
        )
        val normal = CoordinationTask(
            title = "Normal", target = AccountSlot.MUSE_WORKER, message = "x",
            priority = TaskPriority.NORMAL, createdAtMillis = 20
        )
        val important = CoordinationTask(
            title = "Penting", target = AccountSlot.MUSE_LEADER, message = "x",
            priority = TaskPriority.HIGH, createdAtMillis = 10
        )
        assertEquals(
            listOf("Penting", "Normal", "Selesai"),
            TaskBoard.visible(listOf(done, normal, important), null).map { it.title }
        )
    }

    @Test
    fun filterAndCountsAreConsistent() {
        val tasks = listOf(
            CoordinationTask(title = "A", target = AccountSlot.MUSE_WORKER, message = "x"),
            CoordinationTask(
                title = "B", target = AccountSlot.MUSE_WORKER, message = "x",
                status = TaskStatus.REVIEW
            ),
            CoordinationTask(
                title = "C", target = AccountSlot.MUSE_LEADER, message = "x",
                status = TaskStatus.DONE
            )
        )
        assertEquals(listOf("B"), TaskBoard.visible(tasks, TaskStatus.REVIEW).map { it.title })
        assertEquals(2, TaskBoard.activeCount(tasks))
        assertEquals(1, TaskBoard.reviewCount(tasks))
        assertEquals(1, TaskBoard.doneCount(tasks))
    }

    @Test
    fun priorityLabelsAreIndonesian() {
        assertEquals("Santai", TaskPriority.LOW.label)
        assertEquals("Normal", TaskPriority.NORMAL.label)
        assertEquals("Penting", TaskPriority.HIGH.label)
    }
}
