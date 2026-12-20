package id.mikuduo.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MikuDuo081DashboardTest {
    @Test fun groupsMissionTaskAndHandoffHonestly() {
        assertEquals(WorkGroup.WAITING, WorkGrouping.mission(MissionStatus.BRIEF_READY))
        assertEquals(WorkGroup.PROCESSING, WorkGrouping.mission(MissionStatus.RESULT_IN))
        assertEquals(WorkGroup.DONE, WorkGrouping.mission(MissionStatus.DONE))
        assertEquals(WorkGroup.WAITING, WorkGrouping.task(TaskStatus.DRAFT))
        assertEquals(WorkGroup.PROCESSING, WorkGrouping.task(TaskStatus.REVIEW))
        assertEquals(WorkGroup.WAITING, WorkGrouping.handoff("Hasil masuk"))
        assertEquals(WorkGroup.PROCESSING, WorkGrouping.handoff("Direview"))
        assertEquals(WorkGroup.DONE, WorkGrouping.handoff("Selesai"))
    }
}
