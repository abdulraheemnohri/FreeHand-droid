cmake_minimum_required(VERSION 3.22.1)
project(freehandpty C)

add_library(freehandpty SHARED freehand_pty.c)
target_compile_features(freehandpty PRIVATE c_std_11)
target_compile_options(freehandpty PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_libraries(freehandpty PRIVATE log)
