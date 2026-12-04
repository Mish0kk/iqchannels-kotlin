IQChannels Android SDK
==================
SDK для Андроида сделано как обычная андроид-библиотека, которую можно поставить с помощью Gradle.
Библиотека легко интегрируется как обычная зависимость в существующее приложение.

Требования:
* minSdkVersion 21.
* targetSdkVersion 34.


# Установка
IQChannels SDK использует Maven репозиторий Github Packages. Для установки:

1. Сгенерируйте токен доступа к Github Packages с правами `read:packages` на странице https://github.com/settings/tokens/

2. Сохраните имя пользователя и токен доступа в файле `local.properties`:
```
gpr.user=<github_username>
gpr.key=<ghp_token>
```

3. Добавьте файл `local.properties` в `.gitignore`:
```
local.properties
```

4. Добавьте репозиторий `https://maven.pkg.github.com/iqstore/iqchannels-kotlin` в `build.gradle` всего проекта в раздел `allProjects`.
Загрузите `local.properties` и укажите `username` и `password` из них:

```build.gradle
Properties properties = new Properties()
properties.load(project.rootProject.file('local.properties').newDataInputStream())

allprojects {
    repositories {
        jcenter()

        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/iqstore/iqchannels-kotlin")

            credentials(PasswordCredentials) {
                username = properties['gpr.user'] ?: System.getenv("GPR_USER")
                password = properties['gpr.key'] ?: System.getenv("GPR_API_KEY")
            }
        }
    }
}
```

5. Добавьте зависимосить `implementation 'ru.iqstore:iqchannels-sdk-2:2.5.3'` в `build.gradle` модуля приложения.
```build.gradle
dependencies {
    implementation fileTree(dir: 'libs', include: ['*.jar'])   
    implementation 'ru.iqstore:iqchannels-sdk-2:2.5.3'
    // etc...
}
```

6. Соберите проект, `gradle` должен успешно скачать все зависимости.

7. Также подключите репозиторий в build.gradle на уровне проекта
```build.gradle
allprojects {
    repositories {
        maven { url "https://www.jitpack.io" }
    }
}

buildscript {
    repositories {
        maven { url "https://www.jitpack.io" }
    }	
}
```

Подробнее смотрите в официальной документации Github https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry.


# Конфигурация
Приложение разделено на два основных класса: `IQChannels` и `ChatFragment`. Первый представляет собой библиотеку, 
которая реализуюет бизнес-логику. Второй - это фрагмент, который реализует пользовательский интерфейс чата.

Для использования SDK его нужно сконфигурировать. Конфигурировать можно в любом месте приложения, 
где доступен контекст андроида. `ChatFragment` можно спокойно использовать до конфигурации.
Для конфигурации нужно передать адрес чат-сервера и английское название канала в `IQChannels.configure()`.

Пример конфигурации в `Activity.onCreate`.
```kotlin
class MainActivity : AppCompatActivity(),
         NavigationView.OnNavigationItemSelectedListener {
			 
    override fun onCreate(savedInstanceState: Bundle) {
        super.onCreate(savedInstanceState)
        
        setupIQChannels()
    }

    private fun setupIQChannels() {
        // Настраиваем сервер и канал iqchannels.
        IQChannels.configure(this, IQChannelsConfig("https://chat.example.com/", listOf("support"), "support"))
    }
}
```

Пример конфигурации c определенным чатом в `Activity.onCreate`.
```kotlin
class MainActivity : AppCompatActivity(),
         NavigationView.OnNavigationItemSelectedListener {
			 
    override fun onCreate(savedInstanceState: Bundle) {
        super.onCreate(savedInstanceState)
        
        setupIQChannels()
    }

    private fun setupIQChannels() {
        // Настраиваем тип чата (Обычный или с персональным менеджером)
        IQChannels.chatType = ChatType.PERSONAL_MANAGER // REGULAR или PERSONAL_MANAGER
        // Настраиваем сервер со списком каналов iqchannels и каналом для открытия.
        IQChannels.configure(this, IQChannelsConfig("https://chat.example.com/", listOf("support"), "support"), "support")
    }
}
```

# Анонимный режим
По умолчанию в анонимном режиме пользователю предлагается представиться, чтобы начать чать.
Для автоматического создания анонимного пользователя нужно вызвать:

```kotlin
IQChannels.loginAnonymous()
```

Анонимный пользователь привязывается к устройству. Если требуется удалить анонимный чат, тогда
нужно вызывать:

```kotlin
IQChannels.logoutAnonymous()
```

# Отключение экрана авторизации
Если анонимный режим не требуется, то экран авторизации можно отключить, вместо него будет появляться
экран с ошибкой. Для отключения требуется добавить:

```kotlin
IQChannels.authScreenEnabled = false
```

# Логин
Если `login()` не вызывать, тогда IQChannels функционирует в анонимном режиме. В этом случае
клиенту предлагается представиться и начать неавторизованный чат.

Если на сервере настроено подключение к CRM или ДБО, тогда можно авторизовать клиента в этих системах.
Логин/логаут пользователя осуществляется по внешнему токену, специфичному для конкретного приложения.
Для логина требуется вызвать в любом месте приложения:

```kotlin
IQChannels.login("isimple chat token")
```

Для логаута:
```kotlin
IQChannels.logout()
```

После логина внутри SDK авторизуется сессия пользователя и начинается бесконечный цикл, который подключается
к серверу и начинает слушать события о новых сообщения, при обрыве соединения или любой другой ошибке
сессия переподключается к серверу. При отсутствии сети, сессия ждет, когда последняя станет доступна.


# Интерфейс чата
Интерфес чата построен как отдельный фрагмент, который можно использовать в любом месте в приложении.
Интерфейс чата корректно обрабатывает логины/логаут, обнуляет сообщения.

Пример использования в стандартном боковом меню:

```kotlin
class MainActivity : AppCompatActivity(),
	NavigationView.OnNavigationItemSelectedListener {

	override fun onNavigationItemSelected(item: MenuItem): Boolean {
		val fragment: Fragment = when (item.getItemId()) {
			R.id.nav_index -> {
				PlusOneFragment.newInstance()
			}
			R.id.nav_chat -> {
				// Пользователь выбрал чат в меню.
				ChatFragment.newInstance()
			}
			else -> {
				PlusOneFragment.newInstance()
			}
		}

		// Заменяем фрагмент в нашей активити.
		val fragmentManager = supportFragmentManager
		fragmentManager.beginTransaction().replace(R.id.content, fragment).commit()

		// Сворачиваем меню.
		val drawer = findViewById<DrawerLayout>(R.id.drawer_layout)
		drawer.closeDrawer(GravityCompat.START)

		return true
	}
}
```


# Отображение непрочитанных сообщений
Для отображения и обновления непрочитанных сообщений нужно добавить слушателя в IQChannels.
Слушателя можно добавлять в любой момент времени, он корректно обрабатывает переподключения,
логин, логаут.

Пример добавления слушателя в `Activity.onCreate`:
```kotlin
class MainActivity : AppCompatActivity,
        NavigationView.OnNavigationItemSelectedListener,
                   UnreadListener {

    private var unreadSubscription : Cancellable? = null

    override fun onCreate(savedInstanceState: Bundle) {
        super.onCreate(savedInstanceState)
        listenToUnread()
    }

    // Добавляем слушателя непрочитанных сообщений.
    private fun listenToUnread() {
        unreadSubscription = IQChannels.addUnreadListener(this)
    }

    // Показывает текущее количество непрочитанных сообщений.
    override fun unreadChanged(unread: Int) {

    }
}
```

# Отображение расширенных непрочитанных сообщений
Для отображения и обновления расширенных непрочитанных сообщений нужно добавить слушателя в IQChannels.
Слушателя нужно добавлять после конфигурации и логина.

Пример добавления слушателя в `Activity.onCreate`:
```kotlin
class MainActivity : AppCompatActivity,
        NavigationView.OnNavigationItemSelectedListener,
            AdvancedUnreadListener {

    private var advancedUnreadSubscription : Cancellable? = null

    override fun onCreate(savedInstanceState: Bundle) {
        super.onCreate(savedInstanceState)
        listenToAdvancedUnread()
    }

    // Добавляем слушателя расширенных непрочитанных сообщений.
    private fun listenToAdvancedUnread() {
        advancedUnreadSubscription = IQChannels.addAdvancedUnreadListener(this)
    }

    // Показывает текущее количество расширенных непрочитанных сообщений.
    override fun advancedUnreadChanged(unread: AdvancedUnread?) {

    }

    // Выводит ошибки расширенных непрочитанных сообщений
    override fun advancedUnreadException(e: Exception) {
        
    }
}
```

# Настройка пуш-уведомлений
SDK поддерживает пуш-уведомления о новых сообщениях в чате.
Для этого в приложении настроить Firebase Messaging, получить пуш-токен
и передать его в IQChannels.

Передача токена в `Activity.onCreate`:
```kotlin
    override fun onCreate(savedInstanceState: Bundle) {
        super.onCreate(savedInstanceState)
        val token = FirebaseInstanceId.getInstance().getToken()

	    IQChannels.configure(this, IQChannelsConfig("https://chat.example.com/", listOf("support"), "support"))
	    IQChannels.setPushToken(token)
    }
```

Для регистрации HMS-токена, передайте флаг true в методе:
```kotlin
    IQChannels.setPushToken(token, isHuawei = true)
```

# Обработка событий от чата
ChatFragment передает события чата наружу через Fragment Result API.
Достаточно подписаться на fragmentManager и отловить IQChatEvent объект следующим образом:

```kotlin
    supportFragmentManager.setFragmentResultListener(
	    ChatFragment.REQUEST_KEY,
	    this
    ) { _, bundle ->

        when(val res = bundle.getParcelable(ChatFragment.RESULT_KEY_EVENT, IQChatEvent::class.java)) {
            is IQChatEvent.MessagesLoadException -> {
                // handle event
            }
            else -> Unit
        }
    }
```

# Предзаполненные сообщения
ChatFragment принимает предзаполненная сообщения с текстами и файлами:

```kotlin
    val fragment = ChatFragment.newInstance(
        preFilledMessages = PreFilledMessages(
            textMsg = listOf(text),
            fileMsg = selectedFiles.value
        )
    )
```

Чтобы включить кастомную обработку событий, необходимо при создании ChatFragment.newInstance(),
передать на вход список событий, после чего события будут прилетать на выше описанный коллбэк setFragmentResultListener.
Пример:

```kotlin
    ChatFragment.newInstance(
        handledEvents = listOf(
            IQChatEvent.MessagesLoadException::class.java
        )
    )
```

# Кроссегментация
Для того, чтобы запустить режим с несколькими каналами, нужно вызвать инициализацию через IQChannelsFactory:
```kotlin
    IQChannelsFactory().create(
        context = this,
        config = IQChannelsConfig2(
            address = address,
            channels = channels.toList()
        ),
        credentials = ...
    )

    ChannelsFragment.newInstance(navBarEnabled = false)
```

Также можно открыть конкретный канал после инициализации:
```kotlin
    IQChannelsShortCuts.showChat(
        channel = channelName,
        chatType = ChatType.REGULAR,
        fragmentManager,
        containerId = R.id.content
	)
```

# Пример использования стилизации
Для того чтобы поменять стили элементов внутри SDK, нужно передать поддерживаемый JSON файл при инициализации как в примере ниже:
```kotlin
    val stylesJson = // JSON в формате String
    ChatFragment.newInstance(stylesJson = stylesJson)
```

# Пример использования локализации
Для того чтобы поменять язык текста внутри SDK, нужно загрузить файлы локализации в директорию приложения и передать поддерживаемый JSON файл при инициализации как в примере ниже:
```kotlin
    var localizationJson: String? = null // JSON в формате String
    
    val file = File(filesDir, "$languageCode.json")
    if (file.exists()) {
        localizationJson = file.readText()
    }
    ChatFragment.newInstance(localizationJson = localizationJson)
```

# Настройки UI
Для настройки, достаточно указать параметр uiOptions при создании экземпляра класса:
```kotlin
    // Spec
    class UIOptions {
        var disableIMGConfirmationModal: Boolean = false
    }

    class IQChannelsConfig @JvmOverloads constructor(
        val address: String?,
        val channels: List<String>?,
        val chatToOpen: String?,
        logging: Boolean = true,
        val uiOptions: UIOptions = UIOptions(),
    )

    // Example
    IQChannels.configure(
        this, 
        IQChannelsConfig(address, channels, channels.first(), true, UIOptions(true)),
    )
```

# Отображение логов
Для включения или отключения логов от SDK, нужно указать параметр logging при создании экземпляра класса (По умолчанию логи включены):
```kotlin
    var logging = true

    // Example
    IQChannels.configure(
        this, 
        IQChannelsConfig(address, channels, chatToOpen, logging, UIOptions(true)),
    )
```

# Расположение панели "Оператор печатает..."
Для изменения расположения панели, нужно указать параметр showBottomTypingBar в UIOptions при создании экземпляра класса (По умолчанию отображается в шапке чата):
```kotlin
    var showBottomTypingBar = true // Панель отображается над текстовым полем набора сообщения
    showBottomTypingBar = false // Надпись "Оператор печатает..." в шапке чата и заменяет подзаголовок

    // Example
    IQChannels.configure(
        this, 
        IQChannelsConfig(address, channels, chatToOpen, logging, UIOptions(disableIMGConfirmationModal = true, showBottomTypingBar = showBottomTypingBar)),
    )
```

# Пример JSON стилизации для передачи в SDK

```json
{
  "signup": {                 //Авторизация: (только Android)
    "background": {           //Фон
      "light": "#FFFFFF",     //Цвет для светлой темы
      "dark": "#FFFFE0"       //Цвет для темной темы
    },
    "title": {                //Заголовок
      "color": {              //Цвета для светлой и темной темы
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,        //Размер текста
      "text_align": "center", //Выравнивание текста
      "text_style": {
        "bold": true,         //Жирность
        "italic": false       //Курсив
      }
    },
    "subtitle": {             //Подзаголовок
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "input_background": {     //Фон области ввода имени
      "color": {
        "light": "#FFFFFF",
        "dark": "#000000"
      },
      "border": {             //Обводка
        "size": 0,            //Толщина
        "color": {            //Цвета для светлой и темной темы
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0    //Скругление
      }
    },
    "input_text": {           //Текст в поле ввода
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "check_box_disabled": {       //Цвет неактивного чекбокса
      "light": "#сссссс",
      "dark": "#сссссс"
    },
    "check_box_enabled": {       //Цвет активного чекбокса
      "light": "#0d35ff",
      "dark": "#0d35ff"
    },
    "check_box_text": {       //Текст возле чекбокса
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "left",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "button": {               //Кнопка входа
      "background_enabled": { //Активная кнопка
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "background_disabled": { //Неактивная кнопка
        "color": {
          "light": "#555555",
          "dark": "#555555"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "text_enabled": {       //Текст на активной кнопке
        "color": {
          "light": "#FFFFFF",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      },
      "text_disabled": {      //Текст на неактивной кнопке
        "color": {
          "light": "#FFFFFF",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      }
    },
    "error_text": {           //Текст ошибки
      "color": {
        "light": "#c70037",
        "dark": "#c70037"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "app_bar": {                 //Верхняя панель
    "background": {           //Фон панели
      "light": "#FFFFFF",
      "dark": "#FFFFE0"
    },
    "back_button": {          // Цвет иконки "Назад"
      "light": "#000000",
      "dark": "#ffffff"
    },
    "status_label": {         //Текст статуса 
      "color": {
        "light": "#888888",
        "dark": "#888888"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "title_label": {          //Заголовок в шапке чата
      "color": {
        "light": "#888888",
        "dark": "#888888"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "multi_chat": {             //Экран со списком чатов
    "background": {           //Фон
      "light": "#FFFFFF",
      "dark": "#FFFFE0"
    },
    "icon_regular_chat": "https://gas-kvas.com/grafic/uploads/posts/2024-01/gas-kvas-com-p-logotip-cheloveka-na-prozrachnom-fone-4.png", //Иконка общего чата
    "icon_personal_manager_chat": "https://gas-kvas.com/grafic/uploads/posts/2024-01/gas-kvas-com-p-logotip-cheloveka-na-prozrachnom-fone-4.png", //Иконка чата с персональным менеджером
    "icon_info_chat": "https://gas-kvas.com/grafic/uploads/posts/2024-01/gas-kvas-com-p-logotip-cheloveka-na-prozrachnom-fone-4.png", //Иконка информационного чата
    "background_icon": {      //Фон иконки
      "light": "#000000",
      "dark": "#ffffff"
    },
    "title": {                //Заголовок чата 
      "color": {
        "light": "#888888",
        "dark": "#888888"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "last_message": {          //Последнее сообщение
      "color": {
        "light": "#888888",
        "dark": "#888888"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "chat": {                   //Общий чат:
    "background": {           //Фон чата
      "light": "#FFFFFF",
      "dark": "#FFFFE0"
    },
    "date_text": {            //Текст относительной даты чата (по середине)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "chat_history": {         //Верхний индикатор загрузки предыдущих сообщений
      "light": "#008080",
      "dark": "#008080"
    },
    "chat_loader": {          //индикатор загрузки сообщений (основной лоадер)
      "light": "#008080",
      "dark": "#008080"
    },
    "chat_loader_icon": "https://example.com/loader.gif", //Иконка основного лоадера 
    "icon_operator": "https://gas-kvas.com/grafic/uploads/posts/2024-01/gas-kvas-com-p-logotip-cheloveka-na-prozrachnom-fone-4.png", //Иконка оператора
    "system_text": {          //Системные сообщения
      "color": {
        "light": "#888888",
        "dark": "#888888"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "scroll_down_button_background": { //Фон кнопки скролла вниз
      "color": {
        "light": "#FFFFE0",
        "dark": "#808080"
      },
      "border": {
        "size": 1,
        "color": {
          "light": "#E4E8ED",
          "dark": "#E4E8ED"
        }
      }
    },
    "scroll_down_button_icon_color": { //Цвет иконки у кнопки скролла вниз
      "light": "#cccccc",
      "dark": "#cccccc"
    }
  },
  "messages": {               //Сообщение отправка текста (стили применяются ко всем производным сообщениям):
    "background_operator": {  //Фон контейнера (оператор)
      "color": {
        "light": "#FFFFE0",
        "dark": "#808080"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "background_client": {    //Фон контейнера (клиент)
      "color": {
        "light": "#242729",
        "dark": "#808080"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "text_operator": {        //Текст сообщения (оператор)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_client": {          //Текст сообщения (клиент)
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "reply_text_client": {    //Текст сообщения, на которое ответил клиент
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "reply_sender_text_client": {   //Имя отправителя сообщения, на которое ответил клиент
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "reply_left_line_client": {     //Линия слева от ответного сообщения (Клиент)
      "light": "#FF0000",
      "dark": "#FF0000"
    },
    "reply_text_operator": {        //Основной текст ответа со стороны оператора
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "reply_sender_text_operator": { //Имя отправителя сообщения, на которое ответил оператор
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "reply_left_line_operator": {   //Линия слева от ответного сообщения (Оператор)
      "light": "#FF0000",
      "dark": "#FF0000"
    },
    "text_time_operator": {         //Текст времени доставки (Оператор)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_time_client": {           //Текст времени доставки (Клиент)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_up": {                    //Текст над контейнером (Имя оператора/бота)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_rejected_operator": { //Текст файла от оператора при статусе rejected
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_on_checking_operator": { //Текст файла от оператора при статусе on_checking
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_sent_for_checking_operator": { //Текст файла от оператора при статусе sent_for_checking
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_check_error_operator": { //Текст файла от оператора при статусе check_error
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_rejected_client": { //Текст файла от клиента при статусе rejected
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_on_checking_client": { //Текст файла от клиента при статусе on_checking
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_sent_for_checking_client": { //Текст файла от клиента при статусе sent_for_checking
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_state_check_error_client": { //Текст файла от клиента при статусе check_error
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "checkmark_read": {                   //Цвет прочитаннной галочки
      "light": "#cccccc",
      "dark": "#cccccc"
    },
    "checkmark_received": {                //Цвет доставленной галочки
      "light": "#cccccc",
      "dark": "#cccccc"
    },
    "sending": {                          //Цвет кружочка загрузки
      "light": "#cccccc",
      "dark": "#cccccc"
    },
    "error_icon": {                       //Восклицательный знак у ошибки сообщения
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "error_background": {                 //Фон иконки у ошибки сообщения
      "light": "#FF0000",
      "dark": "#FF0000"
    },
    "error_popup_menu_background": {       //Фон попап меню у ошибки сообщения
      "color": {
        "light": "#ffffff",
        "dark": "#ffffff"
      },
      "border": {
        "size": 1,
        "color": {
          "light": "#cccccc",
          "dark": "#cccccc"
        },
        "border-radius": 10
      }
    },
    "error_popup_menu_text": {             //Текст кнопок в попап меню у ошибки сообщения
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "answer": {                 //Ответ на сообщения:
    "text_sender": {          //Текст сообщения над полем ввода
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_message": {         //Текст сообщения в отвеченном сообщении
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "background_text_up_message": {       //Фон текста сообщения над полем ввода
      "light": "#FFFACD",
      "dark": "#808080"
    },
    "icon_cancel": "https://w7.pngwing.com/pngs/21/486/png-transparent-undo-common-toolbar-icon.png",     //Кнопка закрыть/отменить – вид кнопки(изменяется с помощью файла с иконкой)
    "left_line": {                        //Прямая вертикальная линия рядом с сообщением, на которое отвечаем - цвет
      "light": "#FF0000",
      "dark": "#FF0000"
    },
    "text_operator_typing": {             //Текст "Оператор печатает..." (Только Android)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "background_operator_typing": {       //Фон плашки "Оператор печатает..." (Только Android)
      "light": "#FFFACD",
      "dark": "#808080"
    }
  },
  "messages_file": {                      //Сообщение отправка файла:
    "text_filename_client": {             //Цвет названия файла со стороны клиента
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_filename_operator": {           //Цвет названия файла со стороны оператора
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "icon_file_client": "https://1000logos.net/wp-content/uploads/2023/01/Google-Docs-logo.png",      //Иконка файла со стороны клиента
    "icon_file_operator": "https://1000logos.net/wp-content/uploads/2023/01/Google-Docs-logo.png",    //Иконка файла со стороны оператора
    "text_file_size_client": {             //Цвет размера файла со стороны клиента
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_file_size_operator": {            //Цвет размера названия файла со стороны оператора
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "change_segment": {                       //Сообщение с кнопкой для перехода в другой сегмент
    "background_container": {               //Фон сообщения
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "border": {
        "size": 10,
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "border-radius": 50
      }
    },
    "title": {                              //Заголовок сообщения
      "color": {
        "light": "#000000",
        "dark": "#000000"
      },
      "text_size": 22,
      "text_align": "center",
      "text_style": {
        "bold": true,
        "italic": true
      }
    },
    "background_button": {                  //Фон кнопки
      "color": {
        "light": "#008080",
        "dark": "#008080"
      },
      "border": {
        "size": 5,
        "color": {
          "light": "#008080",
          "dark": "#008080"
        },
        "border-radius": 15
      }
    },
    "text_button": {                       //Текст кнопки
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "text_size": 20,
      "text_align": "center",
      "text_style": {
        "bold": true,
        "italic": true
      }
    }
  },
  "rating": {                             //Сообщение оценки качества:
    "background_container": {             //Фон контейнера - по умолчанию как у сообщения
      "color": {
        "light": "#FFFACD",
        "dark": "#808080"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "rating_title": {                     //Заголовок вопроса
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "full_star": "https://img2.freepng.ru/20180621/itr/kisspng-business-5-star-probot-artistry-hotel-farah-5b2bdea0157717.8623271415296016960879.jpg",    //Закрашенная звезда – вид иконки(изменяется с помощью файла с иконкой)
    "empty_star": "https://www.downloadclipart.net/large/rating-star-background-png.png", //Незакрашенная звезда – вид иконки(изменяется с помощью файла с иконкой)
    "sent_rating": {                      //Кнопка отправки оценки
      "background_enabled": {             //Активная кнопка
        "color": {
          "light": "#008080",
          "dark": "#008080"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "background_disabled": {            //Неактивная кнопка
        "color": {
          "light": "#B7B7CA",
          "dark": "#B7B7CA"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "text_enabled": {                   //Текст на активной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      },
      "text_disabled": {                  //Текст на неактивной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      }
    },
    "answer_button": {                    //Кнопки выбора в вопросе
      "background_enabled": {             //Активная кнопка
        "color": {
          "light": "#008080",
          "dark": "#008080"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "background_disabled": {            //Неактивная кнопка
        "color": {
          "light": "#B7B7CA",
          "dark": "#B7B7CA"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "text_enabled": {                   //Текст на активной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      },
      "text_disabled": {                  //Текст на неактивной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      }
    },
    "scale_button": {                     //Кнопки в вопросе типа "Scale"
      "background_enabled": {             //Активная кнопка
        "color": {
          "light": "#008080",
          "dark": "#008080"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "background_disabled": {            //Неактивная кнопка
        "color": {
          "light": "#B7B7CA",
          "dark": "#B7B7CA"
        },
        "border": {
          "size": 0,
          "color": {
            "light": "#000000",
            "dark": "#000000"
          },
          "border-radius": 0
        }
      },
      "text_enabled": {                   //Текст на активной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      },
      "text_disabled": {                  //Текст на неактивной кнопке
        "color": {
          "light": "#ffffff",
          "dark": "#FFFFFF"
        },
        "text_size": 10,
        "text_align": "center",
        "text_style": {
          "bold": false,
          "italic": false
        }
      }
    },
    "scale_min_text": {                   //Текст низкой оценки (Scale)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "left",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "scale_max_text": {                   //Текст высокой оценки (Scale)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "right",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "input_background": {                 //Фон поля ввода в вопросе типа "Input"
      "color": {
        "light": "#ffffff",
        "dark": "#FFFFFF"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "input_text": {                       //Текст поля ввода в вопросе типа "Input"
      "color": {
        "light": "#000000",
        "dark": "#000000"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "feedback_thanks_text": {             //Текст благодарности за прохождение опроса
      "color": {
        "light": "#000000",
        "dark": "#000000"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "tools_to_message": {                   //Панель инструментов (для отправки сообщений):
    "background": {                       //Фон панели
      "light": "#ffffff",
      "dark": "#696969"
    },
    "icon_sent": "https://e7.pngegg.com/pngimages/414/329/png-clipart-computer-icons-share-icon-edit-angle-triangle.png", //Иконка-кнопка для отправки – вид кнопки(изменяется с помощью файла с иконкой)
    "background_icon_sent": {                  //Фон иконки для отправки
      "color": {
        "light": "#DEB887",
        "dark": "#696969"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "background_input": {                  //Фон области ввода текста
      "color": {
        "light": "#DEB887",
        "dark": "#696969"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "text_input": {                        //Текст в поле ввода
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "icon_clip": "https://cdn-icons-png.flaticon.com/512/84/84281.png",  //Иконка-кнопка 'скрепка' - вид кнопки(изменяется с помощью файла с иконкой)
    "background_icon_clip": {                  //Фон иконки для выбора вложений
      "color": {
        "light": "#DEB887",
        "dark": "#696969"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "cursor_color": {                     //Цвет курсора (Только iOS)
      "light": "#525252",
      "dark": "#525252"
    }
  },
  "error": {                              //Страница ошибки:
    "title_error": {                      //Заголовок
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "text_error": {                       //Основной текст
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "icon_error": "https://w7.pngwing.com/pngs/285/84/png-transparent-computer-icons-error-super-8-film-angle-triangle-computer-icons.png",          //Иконка ошибки - вид иконки(изменяется с помощью файла с иконкой)
    "background_button_error": {                  //Фон кнопки
      "color": {
        "light": "#cccccc",
        "dark": "#cccccc"
      },
      "border": {
        "size": 0,
        "color": {
          "light": "#000000",
          "dark": "#000000"
        },
        "border-radius": 0
      }
    },
    "text_button_error": {                       //Текст кнопки
      "color": {
        "light": "#000000",
        "dark": "#000000"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "single-choice": {                    //Single-choice сообщение:
    "background_button": {              //Фон кнопки Single-choice
      "light": "#FFFF00",
      "dark": "#00FFFF"
    },
    "border_button": {                  //Граница IVR кнопки Single-choice (isDropDown)
      "size": 3,
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "border-radius": 10
    },
    "text_button": {                    //Текст кнопки Single-choice
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    },
    "background_IVR": {                 //Фон IVR кнопки Single-choice (isDropDown)
      "light": "#00000000",
      "dark": "#00000000"
    },
    "border_IVR": {                     //Граница IVR кнопки Single-choice (isDropDown)
      "size": 1,
      "color": {
        "light": "#74b928",
        "dark": "#74b928"
      },
      "border-radius": 10
    },
    "text_IVR": {                       //Текст IVR кнопки Single-choice (isDropDown)
      "color": {
        "light": "#000000",
        "dark": "#FFFFFF"
      },
      "text_size": 10,
      "text_align": "center",
      "text_style": {
        "bold": false,
        "italic": false
      }
    }
  },
  "theme": "light"                      //Выбранная тема (светлая/темная)
}
```

# Пример JSON локализации для передачи в SDK

```json
{
  "code": "ru",
  "signup_title": "Представьтесь, пожалуйста,",
  "signup_subtitle": "желательно указать фамилию и имя:",
  "signup_name_placeholder": "Ваше имя",
  "signup_checkbox_text": "Согласие на обработку персональных данных",
  "signup_button_text": "Начать чат",
  "signup_error": "Ошибка: длина имени должна быть не менее 3-х символов.",
  "title_error": "Чат временно недоступен",
  "text_error": "Мы уже все исправляем. Обновите страницу или попробуйте позже",
  "title_error_pm": "Нет закреплённого персонального менеджера",
  "text_error_pm": "Обратитесь в чат с тех. поддержкой",
  "button_error": "Вернуться",
  "status_label": "На связи",
  "status_label_awaiting_network": "Ожидание сети...",
  "operator_typing": "печатает",
  "input_message_placeholder": "Сообщение",
  "text_file_state_rejected": "Небезопасный файл",
  "text_file_state_on_checking": "Файл на проверке",
  "text_file_state_sent_for_check": "Файл отправлен на проверку",
  "text_file_state_check_error": "Ошибка проверки файла",
  "rating_state_pending": "Пожалуйста, оцените качество консультации",
  "rating_state_ignored": "Без оценки оператора",
  "rating_state_rated": "Оценка оператора {{client_rating}} из {{max_rating}}",
  "new_messages": "Новые сообщения",
  "sent_rating": "Отправить",
  "invalid_messsage": "Неподдерживаемый тип сообщения",
  "image_load_error": "Ошибка загрузки",
  "rating_offer_title": "Желаете пройти опрос?",
  "rating_offer_yes": "Да",
  "rating_offer_no": "Нет",
  "sender_name_anonym": "Аноним",
  "sender_name_system": "Система",
  "text_copied": "Сообщение скопировано",
  "copy": "Копировать",
  "reply": "Ответить",
  "resend": "Повторить отправку",
  "delete": "Удалить",
  "file_saved_title": "Успешно!",
  "file_saved_text": "Файл успешно сохранен.",
  "file_saved_error": "Не удалось загрузить файл",
  "photo_saved_success_title": "Успешно!",
  "photo_saved_error_title": "Ошибка!",
  "photo_saved_success_text": "Фото успешно сохранено в галерею.",
  "photo_saved_error_text": "Не удалось сохранить фото.",
  "gallery_permission_denied_title": "Доступ к галерее запрещён",
  "gallery_permission_denied_text": "Пожалуйста, разрешите доступ в настройках, чтобы сохранять фото.",
  "gallery_permission_alert_cancel": "Отмена",
  "gallery_permission_alert_settings": "В настройки",
  "file_size_error": "Слишком большая ширина или высота изображения",
  "file_weight_error": "Превышен максимально допустимый размер файла",
  "file_not_allowed": "Неподдерживаемый тип файла",
  "file_forbidden": "Запрещенный тип файла",
  "gallery": "Галерея",
  "file": "Файл",
  "camera": "Камера",
  "cancel": "Отмена",
  "today": "Сегодня"
}
```

# Выпуск dev- и prod-сборок

SDK собирается и публикуется в Nexus (`sdk_android`, артефакт
`ru.iqstore:iqchannels-sdk-2`) автоматически через CI. Версия артефакта
берётся из CI и руками в коде не задаётся. Отдельно есть рантайм-версия
`SDK_VERSION` в `iqchannels-sdk/src/main/java/ru/iqchannels/sdk/app/IQChannels.kt`
— её значение компилируется в SDK и уходит на сервер (`app_version`).

## Dev-сборка (по коммиту)

Триггер — пуш в **любую** ветку. Делать руками ничего не нужно: CI соберёт
AAR и опубликует его в Nexus с версией вида `<ветка>-dev.<короткий-sha>`,
а также пришлёт уведомление в Telegram.

## Prod-сборка (релиз по тегу)

1. Поднимите рантайм-версию в `IQChannels.kt`:

   ```kotlin
   const val SDK_VERSION = "2.5.3"
   ```

2. Закоммитьте и влейте изменение в `master`.

3. Создайте в GitLab тег с **тем же** номером (`2.5.3`) — через UI
   (Repository → Tags → New tag) или из консоли:

   ```bash
   git tag 2.5.3
   git push origin 2.5.3
   ```

   Именно создание тега запускает prod-пайплайн. Версия опубликованного
   артефакта берётся из имени тега.

4. CI соберёт AAR, опубликует его в Nexus как релиз `2.5.3` и пришлёт
   уведомление в Telegram.

> Версию тега и `SDK_VERSION` нужно держать одинаковыми: номер тега
> определяет версию артефакта в Nexus, а `SDK_VERSION` — версию, которую
> SDK сообщает серверу.

Опубликованные артефакты появляются в Nexus по пути
`sdk_android/ru/iqstore/iqchannels-sdk-2/<версия>/`.
