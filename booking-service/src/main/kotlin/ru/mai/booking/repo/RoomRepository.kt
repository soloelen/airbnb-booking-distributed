package ru.mai.booking.repo

import org.springframework.data.mongodb.repository.MongoRepository
import ru.mai.booking.model.Room

interface RoomRepository : MongoRepository<Room, String>
