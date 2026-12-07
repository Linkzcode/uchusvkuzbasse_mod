package ru.mesh.expressive.data.repository.ruobr

import ru.mesh.expressive.data.model.AttendanceSummary
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.MealTransaction
import ru.mesh.expressive.data.model.MealsBalance
import ru.mesh.expressive.data.model.RatingInfo
import ru.mesh.expressive.data.model.SchoolVisitRecord
import ru.mesh.expressive.data.model.StudentProfile
import ru.mesh.expressive.data.model.SubjectPeriodInfo
import ru.mesh.expressive.data.model.SubjectSummary

/**
 * Демонстрационные данные для региона «Учусь в Кузбассе» (`ProviderType.RUOBR`).
 *
 * Отдельный провайдер, а не общий [ru.mesh.expressive.data.repository.DemoMockDataProvider],
 * потому что демо-данные МЭШ содержат московскую специфику — «ГБОУ Лицей № 1580»,
 * справки ЕМИАС/ДЗМ, карту «Москвёнок». В клиенте Кузбасса ничего этого быть не должно.
 *
 * Структура оценок и периодов (четверти, веса, точки) сохранена специально:
 * она нужна, чтобы проверить UI-калькулятор GPA и сетку оценок без входа в аккаунт.
 */
object RuobrDemoDataProvider {

    val studentProfile = StudentProfile(
        id = "demo_ruobr_student_1",
        personId = 424242L,
        contingentGuid = "00000000-0000-0000-0000-00000000f001",
        classUid = "demo_ruobr_class_1",
        classUnitId = 42001L,
        classLevelId = 8,
        firstName = "Алексей",
        lastName = "Смирнов",
        middleName = "Иванович",
        className = "8-Б",
        schoolName = "МБОУ «Лицей № 62»",
        gpa = 4.67
    )

    val scheduleToday = listOf(
        LessonScheduleItem(
            id = "demo_ruobr_1",
            subject = "Алгебра",
            lessonNumber = 1,
            startTime = "08:30",
            endTime = "09:15",
            room = "Каб. 304",
            teacherName = "Иванова Е.А.",
            mark = 5,
            rawMark = "5",
            markWeight = 1.5,
            markControlForm = "Контрольная работа",
            markComment = "Работа пересдана",
            homework = "№ 244 (а, б), № 248"
        ),
        LessonScheduleItem(
            id = "demo_ruobr_2",
            subject = "Физика",
            lessonNumber = 2,
            startTime = "09:30",
            endTime = "10:15",
            room = "Каб. 210",
            teacherName = "Петров С.В.",
            homework = "Параграф 14, вопросы 1–5"
        ),
        LessonScheduleItem(
            id = "demo_ruobr_3",
            subject = "Русский язык",
            lessonNumber = 3,
            startTime = "10:35",
            endTime = "11:20",
            room = "Каб. 412",
            teacherName = "Смирнова О.Н.",
            mark = 4,
            homework = "Упр. 118 по заданию"
        ),
        LessonScheduleItem(
            id = "demo_ruobr_4",
            subject = "Литература",
            lessonNumber = 4,
            startTime = "11:40",
            endTime = "12:25",
            room = "Каб. 412",
            teacherName = "Смирнова О.Н.",
            homework = "Читать гл. 3–4"
        ),
        LessonScheduleItem(
            id = "demo_ruobr_5",
            subject = "История",
            lessonNumber = 5,
            startTime = "12:45",
            endTime = "13:30",
            room = "Каб. 108",
            teacherName = "Ковалев Д.М.",
            mark = 5,
            homework = "Конспект в тетради"
        ),
        LessonScheduleItem(
            id = "demo_ruobr_pt",
            subject = "Химия",
            lessonNumber = 6,
            startTime = "13:45",
            endTime = "14:30",
            room = "Каб. 302",
            teacherName = "Морозова Т.В.",
            rawMark = "•",
            isPoint = true,
            pointDate = "2026-12-15",
            markControlForm = "Самостоятельная работа",
            homework = "Таблица растворимости"
        )
    )

    val homeworkList = listOf(
        HomeworkItem(
            id = "demo_ruobr_hw_1",
            subject = "Алгебра",
            description = "№ 244 (а, б), № 248 на стр. 62",
            date = "18 августа",
            dueDate = "19 августа",
            isDone = false
        ),
        HomeworkItem(
            id = "demo_ruobr_hw_2",
            subject = "Физика",
            description = "Параграф 14, ответить на вопросы в конце",
            date = "18 августа",
            dueDate = "19 августа",
            isDone = true
        )
    )

    val subjectSummaries = listOf(
        SubjectSummary(
            subject = "Алгебра",
            averageMark = 4.80,
            finalMark = "5",
            marks = listOf(
                MarkItem(
                    id = "dm1",
                    subject = "Алгебра",
                    value = 5,
                    rawValue = "5",
                    weight = 1.5,
                    date = "15.08",
                    topic = "Квадратные уравнения",
                    controlFormName = "Контрольная работа"
                ),
                MarkItem(
                    id = "dm2",
                    subject = "Алгебра",
                    value = 5,
                    weight = 1.5,
                    date = "12.08",
                    topic = "Контрольная работа",
                    isExam = true
                ),
                MarkItem(
                    id = "dm3",
                    subject = "Алгебра",
                    value = 4,
                    weight = 1.0,
                    date = "08.08",
                    topic = "Самостоятельная работа"
                ),
                MarkItem(
                    id = "dm_pt",
                    subject = "Алгебра",
                    value = 0,
                    rawValue = ".",
                    weight = 1.0,
                    date = "18.08",
                    topic = "Тест по формулам",
                    isPoint = true,
                    pointDate = "2026-12-15"
                )
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.80, value = "4.80", fixedValue = "5"),
                SubjectPeriodInfo(title = "2 четверть", average = 4.75, value = "4.75", fixedValue = null)
            ),
            targetMark = 4.60,
            teacher = "Иванова Е.А."
        ),
        SubjectSummary(
            subject = "Физика",
            averageMark = 4.50,
            finalMark = "4",
            marks = listOf(
                MarkItem(id = "dm4", subject = "Физика", value = 5, weight = 1.0, date = "14.08", topic = "Законы Ньютона"),
                MarkItem(id = "dm5", subject = "Физика", value = 4, weight = 1.0, date = "10.08", topic = "Лабораторная работа")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.50, value = "4.50", fixedValue = "4")
            ),
            targetMark = 4.60,
            teacher = "Петров С.В."
        ),
        SubjectSummary(
            subject = "Русский язык",
            averageMark = 4.70,
            finalMark = "5",
            marks = listOf(
                MarkItem(id = "dm6", subject = "Русский язык", value = 5, weight = 1.0, date = "16.08", topic = "Причастный оборот"),
                MarkItem(id = "dm7", subject = "Русский язык", value = 4, weight = 1.0, date = "11.08", topic = "Диктант")
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 4.70, value = "4.70", fixedValue = "5")
            ),
            targetMark = 4.60,
            teacher = "Смирнова О.Н."
        ),
        SubjectSummary(
            subject = "Физическая культура",
            averageMark = 0.0,
            finalMark = "З",
            marks = listOf(
                MarkItem(
                    id = "dm_pe1",
                    subject = "Физическая культура",
                    value = 5,
                    rawValue = "З",
                    weight = 1.0,
                    date = "14.08",
                    topic = "Нормативы ГТО"
                )
            ),
            periods = listOf(
                SubjectPeriodInfo(title = "1 четверть", average = 0.0, value = "", fixedValue = "З")
            ),
            teacher = "Семенов В.А."
        )
    )

    val ratingInfo = RatingInfo(
        classRank = 3,
        totalInClass = 28,
        parallelRank = 12,
        totalInParallel = 115,
        score = 88,
        rankChange = 2
    )

    /** Питание: только баланс и операции по карте, без «Москвёнка». */
    val mealsBalance = MealsBalance(
        clientBalanceRub = 150.00,
        dailyLimitRub = 300.00,
        hotMealSubscribed = true,
        cardId = "420012345",
        transactions = listOf(
            MealTransaction(
                id = "rtx1",
                title = "Столовая (комплексный обед)",
                amountRub = 120.00,
                timestamp = "18.08 12:10",
                isDebit = true
            ),
            MealTransaction(
                id = "rtx2",
                title = "Пополнение счёта",
                amountRub = 500.00,
                timestamp = "17.08 18:40",
                isDebit = false
            )
        )
    )

    /**
     * Посещаемость: проходы по турникету школы + пропуски уроков.
     * Справок ЕМИАС в Кузбассе нет, поэтому список пустой.
     */
    val attendance = AttendanceSummary(
        totalLessons = 48,
        attendedLessons = 46,
        excusedAbsences = 2,
        unexcusedAbsences = 0,
        percentage = 95.8,
        emiasCertificates = emptyList(),
        visits = listOf(
            SchoolVisitRecord(
                date = "Сегодня, 3 сентября",
                timeIn = "08:14",
                timeOut = "15:20",
                duration = "7 ч 6 мин",
                isCurrentlyInSchool = false
            ),
            SchoolVisitRecord(
                date = "Вчера, 2 сентября",
                timeIn = "08:22",
                timeOut = "14:45",
                duration = "6 ч 23 мин",
                isCurrentlyInSchool = false
            ),
            SchoolVisitRecord(
                date = "Понедельник, 1 сентября",
                timeIn = "08:30",
                timeOut = "12:15",
                duration = "3 ч 45 мин",
                isCurrentlyInSchool = false
            )
        )
    )
}
