package ru.mai.booking.repo

import org.springframework.data.mongodb.repository.MongoRepository
import ru.mai.booking.model.Client

interface ClientRepository : MongoRepository<Client, String>
